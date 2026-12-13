package im.zhaojun.zfile.module.storage.driver.local;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.io.file.FileCopier;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.module.storage.driver.StorageBrowser;
import im.zhaojun.zfile.module.storage.driver.StorageContentWriter;
import im.zhaojun.zfile.module.storage.driver.StoragePath;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import lombok.extern.slf4j.Slf4j;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Slf4j
public class LocalStorageDriver implements StorageBrowser, StorageContentWriter {

    private final File root;

    private final String canonicalRoot;

    public LocalStorageDriver(File root) throws IOException {
        this.root = root;
        this.canonicalRoot = root.getCanonicalPath();
    }

    private File file(StoragePath path) {
        File file = new File(root, path.value().substring(1));
        FileUtils.assertPathWithinBase(canonicalRoot, file);
        return file;
    }

    @Override
    public List<Entry> list(StoragePath directory, boolean foldersOnly) throws IOException {
        File folder = file(directory);
        if (!folder.isDirectory()) {
            throw new BizException(ErrorCode.BIZ_FOLDER_NOT_EXIST);
        }
        File[] files = foldersOnly ? folder.listFiles(File::isDirectory) : folder.listFiles();
        if (files == null) {
            throw new IOException("无法读取本地目录 " + folder);
        }
        List<Entry> entries = new ArrayList<>(files.length);
        for (File child : files) {
            entries.add(metadata(child));
        }
        return entries;
    }

    @Override
    public Entry stat(StoragePath path) {
        File file = file(path);
        return file.exists() ? metadata(file) : null;
    }

    private Entry metadata(File file) {
        try {
            BasicFileAttributes attrs = Files.readAttributes(file.toPath(), BasicFileAttributes.class);
            return new Entry(file.getName(), attrs.isDirectory() ? FileTypeEnum.FOLDER : FileTypeEnum.FILE,
                    attrs.isDirectory() ? null : attrs.size(), attrs.lastModifiedTime().toInstant());
        } catch (IOException e) {
            // 枚举后的条目可能已消失或为断链，保留该条目及仍可读取的属性。
            log.debug("无法批量读取本地文件属性，按单项读取: {}", file, e);
            boolean directory = file.isDirectory();
            return new Entry(file.getName(), directory ? FileTypeEnum.FOLDER : FileTypeEnum.FILE,
                    directory ? null : file.length(), Instant.ofEpochMilli(file.lastModified()));
        }
    }

    public void createDirectory(StoragePath directory) {
        try {
            Files.createDirectories(file(directory).toPath());
        } catch (IOException e) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "创建本地目录失败，请检查目录权限或路径", e);
        }
    }

    public boolean delete(StoragePath path) {
        return FileUtil.del(file(path));
    }

    @Override
    public void write(StoragePath path, InputStream content, Long size, boolean createOnly) throws IOException {
        File target = file(path);
        FileUtil.mkdir(target.getParentFile());
        // 原地写入保留目标文件权限，新文件可继承 NAS 共享目录 ACL。
        OutputStream output;
        try {
            output = createOnly ? Files.newOutputStream(target.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
                    : Files.newOutputStream(target.toPath());
        } catch (FileAlreadyExistsException e) {
            throw new BizException(ErrorCode.BIZ_FILE_ALREADY_EXIST, e);
        }
        try (output) {
            content.transferTo(output);
        }
    }

    public void transferIfAbsent(StoragePath source, StoragePath target, boolean copy) {
        var from = file(source).toPath();
        var to = file(target).toPath();
        try {
            if (!copy) {
                Files.move(from, to);
            } else if (Files.isDirectory(from, LinkOption.NOFOLLOW_LINKS)) {
                if (to.toFile().getCanonicalFile().toPath().startsWith(from.toRealPath())) {
                    throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "不能将目录复制到自身或其子目录");
                }
                try (var paths = Files.walk(from)) {
                    var iterator = paths.iterator();
                    while (iterator.hasNext()) {
                        var path = iterator.next();
                        Files.copy(path, to.resolve(from.relativize(path)), LinkOption.NOFOLLOW_LINKS);
                    }
                }
            } else {
                Files.copy(from, to, LinkOption.NOFOLLOW_LINKS);
            }
        } catch (FileAlreadyExistsException e) {
            throw new BizException(ErrorCode.BIZ_FILE_ALREADY_EXIST, e);
        } catch (IOException e) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "本地文件操作失败", e);
        }
    }

    public void copy(StoragePath source, StoragePath target) {
        File from = file(source);
        File to = file(target);
        if (from.isFile() && to.isDirectory()) {
            throw new BizException(ErrorCode.BIZ_FILE_ALREADY_EXIST, "无法复制：目标位置已有同名目录，请更换目标名称或路径");
        }
        if (from.isDirectory()) {
            FileCopier.create(from, to).setOverride(true).setCopyContentIfDir(true).copy();
        } else {
            FileUtil.copy(from, to, true);
        }
    }

    public void move(StoragePath source, StoragePath target) {
        File from = file(source);
        File to = file(target);
        if (to.isDirectory()) {
            throw new BizException(ErrorCode.BIZ_FILE_ALREADY_EXIST, "无法移动：目标位置已有同名目录，请更换目标名称或路径");
        }
        FileUtil.move(from, to, true);
    }

    public void rename(StoragePath source, String name) {
        FileUtils.checkNameSecurity(name);
        File from = file(source);
        File to = new File(from.getParentFile(), name);
        FileUtils.assertPathWithinBase(canonicalRoot, to);
        if (from.isFile() && to.isDirectory()) {
            throw new BizException(ErrorCode.BIZ_FILE_ALREADY_EXIST, "无法重命名：目标位置已有同名目录，请更换目标名称或路径");
        }
        FileUtil.rename(from, name, true);
    }

    public File downloadFile(StoragePath path) {
        File file = file(path);
        if (!file.exists()) {
            throw new NotFoundAccessException(ErrorCode.BIZ_FILE_NOT_EXIST);
        }
        return file;
    }

    public FileChannel openReadChannel(StoragePath path) throws IOException {
        File file = file(path);
        if (!file.isFile()) {
            throw new NotFoundAccessException(ErrorCode.BIZ_FILE_NOT_EXIST);
        }
        return FileChannel.open(file.toPath(), StandardOpenOption.READ);
    }

}