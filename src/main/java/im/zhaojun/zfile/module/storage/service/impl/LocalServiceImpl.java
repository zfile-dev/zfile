package im.zhaojun.zfile.module.storage.service.impl;

import im.zhaojun.zfile.module.storage.service.query.model.BrowseDirectory;
import cn.hutool.core.io.FileUtil;
import cn.hutool.extra.spring.SpringUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.biz.FilePathSecurityBizException;
import im.zhaojun.zfile.core.exception.biz.InitializeStorageSourceBizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.io.EnsureContentLengthInputStreamResource;
import im.zhaojun.zfile.core.net.rest.throttle.TransferRateLimiter;
import im.zhaojun.zfile.core.util.DownloadPresentationResolver;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.container.ContainerEnvDetector;
import im.zhaojun.zfile.core.util.container.MountPoint;
import im.zhaojun.zfile.module.storage.annotation.FileOperatorCheck;
import im.zhaojun.zfile.module.storage.driver.StorageBrowser.Entry;
import im.zhaojun.zfile.module.storage.driver.StoragePath;
import im.zhaojun.zfile.module.storage.service.upload.UploadConflictStrategyContext;
import im.zhaojun.zfile.module.storage.driver.local.LocalStorageDriver;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.LocalParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.ActiveContentSecurityService;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.AccessDeniedException;
import java.nio.file.NoSuchFileException;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * @author zhaojun
 */
@Service
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
@Slf4j
public class LocalServiceImpl extends AbstractProxyTransferService<LocalParam> {

    @jakarta.annotation.Resource
    private ContainerEnvDetector containerEnvDetector;

    @jakarta.annotation.Resource
    private ActiveContentSecurityService activeContentSecurityService;

    private LocalStorageDriver driver;

    private LocalStorageDriver driver() {
        if (driver == null) {
            try {
                driver = new LocalStorageDriver(new File(param.getFilePath()));
            } catch (IOException e) {
                throw new FilePathSecurityBizException(param.getFilePath());
            }
        }
        return driver;
    }

    @Override
    public void init() {
        File file = new File(param.getFilePath());
        try {
            Files.readAttributes(file.toPath(), BasicFileAttributes.class);
            driver = new LocalStorageDriver(file);
        } catch (NoSuchFileException e) {
            String errMsg = String.format("文件路径:「%s」不存在, 请检查是否填写正确.", file.getAbsolutePath());
            throw new InitializeStorageSourceBizException(errMsg, storageId, e);
        } catch (AccessDeniedException e) {
            String errMsg = String.format("无法访问文件路径:「%s」, 请检查程序运行账户的目录权限.", file.getAbsolutePath());
            throw new InitializeStorageSourceBizException(errMsg, storageId, e);
        } catch (IOException e) {
            String errMsg = String.format("文件路径:「%s」解析真实路径失败: %s", file.getAbsolutePath(), e.getMessage());
            throw new InitializeStorageSourceBizException(errMsg, storageId, e);
        }
        // 容器环境下校验 filePath 是否在 bind 挂载内, 未命中仅告警, 不阻断初始化
        warnIfFilePathNotInBindMount();
    }


    /**
     * 容器环境下检查本地存储源的 {@link LocalParam#getFilePath()} 是否落在任一宿主 bind 挂载内.
     *
     * <p>未命中任何挂载时, 容器重启会导致该目录下数据丢失, 输出 WARN 日志便于排查;
     * 非容器环境或路径已落在挂载内时静默返回, 不影响业务流程, 也不抛出异常.
     */
    private void warnIfFilePathNotInBindMount() {
        if (!containerEnvDetector.isInContainer()) {
            return;
        }
        String filePath = param.getFilePath();
        if (filePath == null || filePath.isBlank()) {
            return;
        }
        List<MountPoint> bindMounts = containerEnvDetector.getBindMounts();
        boolean inMount = bindMounts.stream()
                .anyMatch(m -> filePath.equals(m.getPath())
                        || filePath.startsWith(m.getPath() + "/"));
        if (!inMount) {
            log.warn("[storage:{}] 本地存储源 filePath '{}' 未在任何 bind 挂载内, 容器重启后数据可能丢失. 已识别挂载: {}",
                    storageId, filePath,
                    bindMounts.stream().map(MountPoint::getPath).toList());
        }
    }


    @Override
    public List<FileItemResult> fileList(String visibleFolderPath) throws Exception {
        return listForBrowse(new BrowseDirectory(getCurrentUserBasePath(), visibleFolderPath));
    }

    @Override
    public List<FileItemResult> listForBrowse(BrowseDirectory directory) {
        return listLocalFiles(directory, shouldGenerateFileDownloadUrl(), false);
    }

    /** 普通浏览在过滤后统一签发最终链接；其他列举入口保留存储源下载地址。 */
    @Override
    @FileOperatorCheck(FileOperatorTypeEnum.AVAILABLE)
    public List<FileItemResult> listMetadataForBrowse(BrowseDirectory directory) {
        return listLocalFiles(directory, false, isProxyDownloadEnabled());
    }

    @FileOperatorCheck(FileOperatorTypeEnum.AVAILABLE)
    public List<FileItemResult> readFileMetadata(BrowseDirectory directory, List<String> names) {
        List<FileItemResult> items = new ArrayList<>();
        for (String name : new LinkedHashSet<>(names)) {
            FileUtils.checkNameSecurity(name);
            StoragePath path = new StoragePath(StringUtils.concat(directory.getStoragePath().value(), name));
            Entry entry = driver().stat(path);
            if (entry != null && entry.type() == FileTypeEnum.FILE && name.equals(entry.name())) {
                items.add(toFileItem(entry, directory.getVisiblePath()));
            }
        }
        return items;
    }

    private List<FileItemResult> listLocalFiles(BrowseDirectory location, boolean includeUrl, boolean validateProxyPath) {
        StoragePath directory = location.getStoragePath();
        String visibleFolderPath = location.getVisiblePath();
        List<Entry> entries;
        try {
            entries = driver().list(directory, StorageContextFlag.FOLDERS_ONLY.isActive());
        } catch (IOException e) {
            throw new SystemException(ErrorCode.SYSTEM_FOLDER_READ_FAILED.getCode(), "无法读取目录：" + visibleFolderPath, e);
        }
        if (validateProxyPath) {
            for (Entry entry : entries) {
                if (entry.type() == FileTypeEnum.FILE) {
                    FileUtils.checkPathSecurity(StringUtils.concat(directory.value(), entry.name()));
                }
            }
        }
        return toFileList(entries, visibleFolderPath, directory, includeUrl);
    }

    @Override
    public FileItemResult getFileItem(String visiblePath) {
        StoragePath path = toStoragePath(visiblePath);
        Entry entry = driver().stat(path);
        if (entry == null) {
            return null;
        }
        FileItemResult item = toFileItem(entry, FileUtils.getParentPath(visiblePath));
        if (entry.type() == FileTypeEnum.FILE && shouldGenerateFileDownloadUrl()) {
            item.setUrl(getDownloadUrl(StringUtils.trimEndSlashes(path.value())));
        }
        return item;
    }

    @Override
    public boolean newFolder(String path, String name) {
        FileUtils.checkPathSecurity(path);
        FileUtils.checkNameSecurity(name);
        driver().createDirectory(toStoragePath(StringUtils.concat(path, name)));
        log.debug("本地存储创建文件夹成功, 存储源 ID: {}, 路径: {}, 名称: {}", storageId, path, name);
        return true;
    }

    @Override
    public boolean deleteFile(String path, String name) {
        FileUtils.checkPathSecurity(path);
        FileUtils.checkNameSecurity(name);
        boolean result = driver().delete(toStoragePath(StringUtils.concat(path, name)));
        if (result) {
            log.info("本地存储删除文件成功, 存储源 ID: {}, 路径: {}, 名称: {}", storageId, path, name);
        } else {
            log.warn("本地存储删除文件失败, 存储源 ID: {}, 路径: {}, 名称: {}", storageId, path, name);
        }
        return result;
    }

    @Override
    public boolean deleteFolder(String path, String name) {
        return deleteFile(path, name);
    }


    @Override
    public boolean renameFile(String path, String name, String newName) {
        return operateFile(path, name, path, newName, FileOperatorTypeEnum.RENAME);
    }


    @Override
    public boolean renameFolder(String path, String name, String newName) {
        return operateFile(path, name, path, newName, FileOperatorTypeEnum.RENAME);
    }


    @Override
    public StorageTypeEnum getStorageTypeEnum() {
        return StorageTypeEnum.LOCAL;
    }


    @Override
    public void uploadFile(String visiblePath, InputStream inputStream, Long size) throws IOException {
        driver().write(toStoragePath(visiblePath), inputStream, size, UploadConflictStrategyContext.requiresConditionalCreate());
        log.info("本地存储上传文件完成, 存储源 ID: {}, 路径: {}, 大小: {}", storageId, visiblePath, size);
    }

    @Override
    public boolean copyFile(String path, String name, String targetPath, String targetName) {
        return operateFile(path, name, targetPath, targetName, FileOperatorTypeEnum.COPY);
    }

    @Override
    public boolean copyFolder(String path, String name, String targetPath, String targetName) {
        return operateFile(path, name, targetPath, targetName, FileOperatorTypeEnum.COPY);
    }

    @Override
    public boolean moveFile(String path, String name, String targetPath, String targetName) {
        return operateFile(path, name, targetPath, targetName, FileOperatorTypeEnum.MOVE);
    }

    @Override
    public boolean moveFolder(String path, String name, String targetPath, String targetName) {
        return operateFile(path, name, targetPath, targetName, FileOperatorTypeEnum.MOVE);
    }

    private boolean operateFile(String path, String name, String newPath, String newName, FileOperatorTypeEnum operatorTypeEnum) {
        FileUtils.checkPathSecurity(path, newPath);
        FileUtils.checkNameSecurity(name, newName);

        if (StringUtils.equals(path, newPath) && StringUtils.equals(name, newName)) {
            return true;
        }

        String accessRoot = getCurrentUserBasePath();
        StoragePath source = StoragePath.resolve(accessRoot, StringUtils.concat(path, name));
        if (UploadConflictStrategyContext.requiresConditionalCreate()) {
            StoragePath target = StoragePath.resolve(accessRoot, StringUtils.concat(newPath, newName));
            driver().transferIfAbsent(source, target, operatorTypeEnum == FileOperatorTypeEnum.COPY);
        } else if (operatorTypeEnum == FileOperatorTypeEnum.RENAME) {
            driver().rename(source, newName);
        } else {
            StoragePath target = StoragePath.resolve(accessRoot, StringUtils.concat(newPath, newName));
            switch (operatorTypeEnum) {
                case COPY -> driver().copy(source, target);
                case MOVE -> driver().move(source, target);
                default -> throw new IllegalArgumentException("不支持的操作类型: " + operatorTypeEnum);
            }
        }
        return true;
    }


    @Override
    public String getUploadUrl(String path, String name, Long size) {
        return super.getProxyUploadUrl(path, name);
    }


    /**
     * {@inheritDoc}
     */
    @Override
    public RangeReader openRangeReader(String storageFilePath) throws IOException {
        FileChannel channel = driver().openReadChannel(new StoragePath(storageFilePath));
        return new RangeReader() {

            @Override
            public int read(long position, byte[] buffer, int offset, int length) throws IOException {
                return channel.read(ByteBuffer.wrap(buffer, offset, length), position);
            }

            @Override
            public void close() throws IOException {
                channel.close();
            }

        };
    }

    @Override
    public ResponseEntity<Resource> downloadToStream(String storageFilePath) {
        File file = driver().downloadFile(new StoragePath(storageFilePath));
        Resource body;

        TransferRateLimiter rateLimiter = SpringUtil.getBean(TransferRateLimiter.class);
        Integer effectiveProxyLimitSpeed = rateLimiter.resolveLimit(this::getEffectiveProxyLimitSpeed);
        boolean enableRange = isEffectiveEnableRange(param.isEnableRange(), true);
        if (enableRange && effectiveProxyLimitSpeed == null) {
            // 允许多线程下载且不限速
            body = new FileSystemResource(file);
        } else if (enableRange) {
            // 允许多线程下载，但限速
            BufferedInputStream bufferedInputStream = FileUtil.getInputStream(file);
            body = new EnsureContentLengthInputStreamResource(
                    rateLimiter.limit(bufferedInputStream, effectiveProxyLimitSpeed), file.length());
        } else if (effectiveProxyLimitSpeed == null) {
            // 不允许多线程下载, 但不限速
            body = new InputStreamResource(FileUtil.getInputStream(file));
        } else {
            // 不允许多线程下载，但限速
            body = new InputStreamResource(rateLimiter.limit(FileUtil.getInputStream(file), effectiveProxyLimitSpeed));
        }

        String fileName = file.getName();
        DownloadPresentationResolver.DownloadPresentation presentation =
                activeContentSecurityService.resolveDownloadPresentation(fileName, param.isProxyLinkForceDownload());

        HttpHeaders headers = new HttpHeaders();
        ContentDisposition contentDisposition = ContentDisposition
                .builder(presentation.attachment() ? "attachment" : "inline")
                .filename(fileName, StandardCharsets.UTF_8)
                .build();
        headers.setContentDisposition(contentDisposition);
        if (StringUtils.isNotBlank(presentation.contentSecurityPolicy())) {
            headers.set("Content-Security-Policy", presentation.contentSecurityPolicy());
        }
        if (presentation.noSniff()) {
            headers.set("X-Content-Type-Options", "nosniff");
        }

        return ResponseEntity
                .ok()
                .headers(headers)
                .contentLength(file.length())
                .contentType(presentation.contentType())
                .body(body);
    }


    @Override
    public StorageSourceMetadata getStorageSourceMetadata() {
        StorageSourceMetadata storageSourceMetadata = new StorageSourceMetadata();
        storageSourceMetadata.setUploadType(StorageSourceMetadata.UploadType.PROXY);
        storageSourceMetadata.setNeedCreateFolderBeforeUpload(false);
        return storageSourceMetadata;
    }

}