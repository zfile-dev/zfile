package im.zhaojun.zfile.module.storage.service.impl;

import im.zhaojun.zfile.module.storage.driver.StoragePath;
import com.hierynomus.msdtyp.AccessMask;
import com.hierynomus.mserref.NtStatus;
import com.hierynomus.msfscc.FileAttributes;
import com.hierynomus.msfscc.fileinformation.FileAllInformation;
import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation;
import com.hierynomus.mssmb2.SMB2CreateDisposition;
import com.hierynomus.mssmb2.SMB2CreateOptions;
import com.hierynomus.mssmb2.SMB2ShareAccess;
import com.hierynomus.mssmb2.SMBApiException;
import com.hierynomus.smbj.common.SMBRuntimeException;
import com.hierynomus.smbj.share.Directory;
import com.hierynomus.smbj.share.DiskEntry;
import com.hierynomus.smbj.share.DiskShare;
import com.hierynomus.smbj.share.File;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.RequestHolder;
import im.zhaojun.zfile.core.util.RequestUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.SmbParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import im.zhaojun.zfile.module.storage.support.smb.SmbShareConnection;
import org.apache.commons.io.input.BoundedInputStream;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpRange;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Date;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

/**
 * SMB 存储源，经 smbj 访问 SMB 2/3 共享。
 *
 * <p>ZFile 路径以 {@code /} 分隔；共享内路径以 {@code \} 分隔、不以分隔符开头，空串表示共享根目录。
 * 每个操作的第一个请求经 {@link SmbShareConnection#firstRequest} 发出，其后的请求失败直接上抛。</p>
 *
 * @author zhaojun
 */
@Service
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class SmbServiceImpl extends AbstractProxyTransferService<SmbParam> {

    // smbj 的流会预取下一块，播放器只探测几个字节时改用定长读取。大区间保留流式预取。
    private static final int DIRECT_READ_LIMIT = 1024 * 1024;

    private static final Set<String> AUTH_TYPES =
            Set.of(SmbParam.AUTH_TYPE_PASSWORD, SmbParam.AUTH_TYPE_GUEST, SmbParam.AUTH_TYPE_ANONYMOUS);

    private static final Set<NtStatus> NOT_FOUND_STATUSES = Set.of(
            NtStatus.STATUS_OBJECT_NAME_NOT_FOUND,
            NtStatus.STATUS_OBJECT_PATH_NOT_FOUND,
            NtStatus.STATUS_FILE_IS_A_DIRECTORY,
            NtStatus.STATUS_NOT_A_DIRECTORY);

    /**
     * Windows 对不支持的 FSCTL 返回 STATUS_INVALID_DEVICE_REQUEST，smbj 的 {@link NtStatus} 未收录该值。
     */
    private static final long STATUS_INVALID_DEVICE_REQUEST = 0xC0000010L;

    private final Function<SmbParam, SmbShareConnection> connectionFactory;

    private SmbShareConnection connection;

    public SmbServiceImpl() {
        this(SmbShareConnection::new);
    }

    SmbServiceImpl(Function<SmbParam, SmbShareConnection> connectionFactory) {
        this.connectionFactory = connectionFactory;
    }

    @Override
    public void init() {
        validateParam();
        connection = connectionFactory.apply(param);
    }

    /**
     * 认证方式和用户名的组合由前端按条件显示，保存时无法逐字段声明必填，在此统一校验。
     */
    private void validateParam() {
        String authType = param.getAuthType();
        if (!AUTH_TYPES.contains(authType)) {
            throw new BizException(ErrorCode.BIZ_SMB_PARAM_INVALID, "认证方式必须为账号密码、访客或匿名");
        }
        if (SmbParam.AUTH_TYPE_PASSWORD.equals(authType) && StringUtils.isBlank(param.getUsername())) {
            throw new BizException(ErrorCode.BIZ_SMB_PARAM_INVALID, "认证方式为账号密码时用户名不能为空");
        }
        // smbj 收到匿名会话标志后会把会话改为不签名且不报错，「要求签名」会静默失效；匿名会话也没有可用于加密的会话密钥。
        if (SmbParam.AUTH_TYPE_ANONYMOUS.equals(authType) && (param.isRequireSigning() || param.isRequireEncryption())) {
            throw new BizException(ErrorCode.BIZ_SMB_PARAM_INVALID, "匿名认证不能与「要求签名」或「要求加密」同时使用");
        }
        String shareName = param.getShareName();
        if (StringUtils.isBlank(shareName) || shareName.contains("/") || shareName.contains("\\")) {
            throw new BizException(ErrorCode.BIZ_SMB_PARAM_INVALID, "共享名不能为空，且不能包含斜杠");
        }
    }

    @Override
    public StorageTypeEnum getStorageTypeEnum() {
        return StorageTypeEnum.SMB;
    }

    @Override
    public List<FileItemResult> fileList(String folderPath) {
        FileUtils.checkPathSecurity(folderPath);
        String smbPath = userPath(folderPath);

        List<FileIdBothDirectoryInformation> entries;
        try {
            entries = connection.firstRequest(share -> share.list(smbPath));
        } catch (SMBApiException e) {
            if (NOT_FOUND_STATUSES.contains(e.getStatus())) {
                throw new BizException(ErrorCode.BIZ_FOLDER_NOT_EXIST, ErrorCode.BIZ_FOLDER_NOT_EXIST.getMessage() + ": " + smbPath, e);
            }
            throw translate(e, "列出目录", smbPath);
        } catch (IOException | SMBRuntimeException e) {
            throw new SystemException("SMB 列出目录失败: " + smbPath + ", " + e.getMessage(), e);
        }

        List<FileItemResult> result = new ArrayList<>();
        for (FileIdBothDirectoryInformation entry : entries) {
            if (isDotEntry(entry.getFileName())) {
                continue;
            }
            boolean folder = isDirectory(entry.getFileAttributes());
            result.add(toFileItem(entry.getFileName(), folder, entry.getEndOfFile(), entry.getLastWriteTime().toEpochMillis(), folderPath));
        }
        return result;
    }

    @Override
    public FileItemResult getFileItem(String pathAndName) {
        FileUtils.checkPathSecurity(pathAndName);
        String smbPath = userPath(pathAndName);

        FileAllInformation information;
        try {
            information = connection.firstRequest(share -> share.getFileInformation(smbPath));
        } catch (SMBApiException e) {
            if (NOT_FOUND_STATUSES.contains(e.getStatus())) {
                return null;
            }
            throw translate(e, "读取文件信息", smbPath);
        } catch (IOException | SMBRuntimeException e) {
            throw new SystemException("SMB 读取文件信息失败: " + smbPath + ", " + e.getMessage(), e);
        }

        boolean folder = information.getStandardInformation().isDirectory();
        return toFileItem(FileUtils.getName(pathAndName), folder, information.getStandardInformation().getEndOfFile(),
                information.getBasicInformation().getLastWriteTime().toEpochMillis(), FileUtils.getParentPath(pathAndName));
    }

    @Override
    public boolean newFolder(String path, String name) {
        FileUtils.checkPathSecurity(path);
        FileUtils.checkNameSecurity(name);
        String smbPath = userPath(path, name);

        return execute("新建文件夹", smbPath, () -> {
            connection.firstRequest(share -> openNewDirectory(share, smbPath)).close();
            return true;
        });
    }

    @Override
    public boolean deleteFile(String path, String name) {
        FileUtils.checkPathSecurity(path);
        FileUtils.checkNameSecurity(name);
        String smbPath = userPath(path, name);

        return execute("删除文件", smbPath, () -> {
            try (DiskEntry file = connection.firstRequest(share -> openForDelete(share, smbPath, false))) {
                file.deleteOnClose();
            }
            return true;
        });
    }

    /**
     * 逐项递归删除，以便失败时报告具体路径；已删除的内容无法恢复。
     */
    @Override
    public boolean deleteFolder(String path, String name) {
        FileUtils.checkPathSecurity(path);
        FileUtils.checkNameSecurity(name);
        String smbPath = userPath(path, name);

        FileAllInformation information = execute("删除文件夹", smbPath,
                () -> connection.firstRequest(share -> share.getFileInformation(smbPath)));
        if (!information.getStandardInformation().isDirectory()) {
            throw new BizException(ErrorCode.BIZ_FOLDER_NOT_EXIST, ErrorCode.BIZ_FOLDER_NOT_EXIST.getMessage() + ": " + smbPath);
        }
        AtomicReference<String> current = new AtomicReference<>(smbPath);
        return execute("删除文件夹", smbPath, current, "此前已删除的内容不会恢复", () -> {
            deleteRecursively(connection.share(), smbPath, current);
            return true;
        });
    }

    private void deleteRecursively(DiskShare share, String directoryPath, AtomicReference<String> current) {
        current.set(directoryPath);
        for (FileIdBothDirectoryInformation entry : share.list(directoryPath)) {
            if (isDotEntry(entry.getFileName())) {
                continue;
            }
            String childPath = childPath(directoryPath, entry.getFileName());
            if (isDirectory(entry.getFileAttributes())) {
                deleteRecursively(share, childPath, current);
            } else {
                current.set(childPath);
                try (DiskEntry file = openForDelete(share, childPath, false)) {
                    file.deleteOnClose();
                }
            }
        }
        current.set(directoryPath);
        try (DiskEntry directory = openForDelete(share, directoryPath, true)) {
            directory.deleteOnClose();
        }
    }

    @Override
    public boolean copyFile(String path, String name, String targetPath, String targetName) {
        FileUtils.checkPathSecurity(path, targetPath);
        FileUtils.checkNameSecurity(name, targetName);
        String sourcePath = userPath(path, name);
        String targetSmbPath = userPath(targetPath, targetName);

        return execute("复制文件", sourcePath + " → " + targetSmbPath, () -> {
            File source = connection.firstRequest(share -> openForRead(share, sourcePath));
            copyOpenedFile(source, targetSmbPath);
            return true;
        });
    }

    /**
     * 递归复制，失败时报告具体路径，此前已复制的内容保留在目标位置。
     */
    @Override
    public boolean copyFolder(String path, String name, String targetPath, String targetName) {
        FileUtils.checkPathSecurity(path, targetPath);
        FileUtils.checkNameSecurity(name, targetName);
        String sourcePath = userPath(path, name);
        String targetSmbPath = userPath(targetPath, targetName);
        // 目标位于源目录内时，递归会不断读到新建的目标目录；SMB 服务器多数大小写不敏感，按不敏感比较。
        if (isSameOrDescendant(targetSmbPath, sourcePath)) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "不能将文件夹复制到其自身或子目录中");
        }

        List<FileIdBothDirectoryInformation> entries = execute("复制文件夹", sourcePath,
                () -> connection.firstRequest(share -> share.list(sourcePath)));
        DiskShare share = execute("复制文件夹", targetSmbPath, () -> {
            DiskShare targetShare = connection.share();
            openNewDirectory(targetShare, targetSmbPath).close();
            return targetShare;
        });
        AtomicReference<String> current = new AtomicReference<>(sourcePath);
        return execute("复制文件夹", sourcePath, current, "此前已复制的内容保留在目标位置", () -> {
            copyChildren(share, entries, sourcePath, targetSmbPath, current);
            return true;
        });
    }

    private void copyChildren(DiskShare share, List<FileIdBothDirectoryInformation> entries, String sourcePath,
                              String targetPath, AtomicReference<String> current) throws Exception {
        for (FileIdBothDirectoryInformation entry : entries) {
            if (isDotEntry(entry.getFileName())) {
                continue;
            }
            String childSource = childPath(sourcePath, entry.getFileName());
            String childTarget = childPath(targetPath, entry.getFileName());
            current.set(childSource);
            if (isDirectory(entry.getFileAttributes())) {
                List<FileIdBothDirectoryInformation> children = share.list(childSource);
                current.set(childTarget);
                openNewDirectory(share, childTarget).close();
                copyChildren(share, children, childSource, childTarget, current);
            } else {
                copyOpenedFile(openForRead(share, childSource), childTarget);
            }
        }
    }

    /**
     * 以服务端复制（FSCTL_SRV_COPYCHUNK）把已打开的源文件复制到新建的目标文件，并关闭源文件。
     * 复制失败时删除新建的目标文件，避免留下不完整的副本。
     */
    private void copyOpenedFile(File source, String targetPath) throws Exception {
        try (source; File target = source.getDiskShare().openFile(targetPath,
                EnumSet.of(AccessMask.GENERIC_READ, AccessMask.GENERIC_WRITE), null,
                EnumSet.of(SMB2ShareAccess.FILE_SHARE_READ), SMB2CreateDisposition.FILE_CREATE, null)) {
            try {
                source.remoteCopyTo(target);
            } catch (Exception e) {
                try {
                    target.deleteOnClose();
                } catch (RuntimeException cleanupFailure) {
                    e.addSuppressed(cleanupFailure);
                }
                if (e instanceof SMBApiException apiException && isCopyUnsupported(apiException)) {
                    throw new BizException(ErrorCode.BIZ_SMB_SERVER_COPY_UNSUPPORTED, e);
                }
                throw e;
            }
        }
    }

    private static boolean isCopyUnsupported(SMBApiException e) {
        return e.getStatus() == NtStatus.STATUS_NOT_SUPPORTED || e.getStatusCode() == STATUS_INVALID_DEVICE_REQUEST;
    }

    @Override
    public boolean moveFile(String path, String name, String targetPath, String targetName) {
        FileUtils.checkPathSecurity(path, targetPath);
        FileUtils.checkNameSecurity(name, targetName);
        return rename("移动文件", userPath(path, name), userPath(targetPath, targetName), false);
    }

    @Override
    public boolean moveFolder(String path, String name, String targetPath, String targetName) {
        FileUtils.checkPathSecurity(path, targetPath);
        FileUtils.checkNameSecurity(name, targetName);
        return rename("移动文件夹", userPath(path, name), userPath(targetPath, targetName), true);
    }

    @Override
    public boolean renameFile(String path, String name, String newName) {
        FileUtils.checkPathSecurity(path);
        FileUtils.checkNameSecurity(name, newName);
        return rename("重命名文件", userPath(path, name), userPath(path, newName), false);
    }

    @Override
    public boolean renameFolder(String path, String name, String newName) {
        FileUtils.checkPathSecurity(path);
        FileUtils.checkNameSecurity(name, newName);
        return rename("重命名文件夹", userPath(path, name), userPath(path, newName), true);
    }

    /**
     * SMB 重命名作用于已打开的句柄，打开时须申请 DELETE 访问权限；目标已存在时不覆盖。
     */
    private boolean rename(String action, String sourcePath, String targetPath, boolean folder) {
        return execute(action, sourcePath + " → " + targetPath, () -> {
            try (DiskEntry entry = connection.firstRequest(share -> openForDelete(share, sourcePath, folder))) {
                entry.rename(targetPath, false);
            }
            return true;
        });
    }

    @Override
    public ResponseEntity<Resource> downloadToStream(String pathAndName) throws Exception {
        FileUtils.checkPathSecurity(pathAndName);
        String smbPath = storagePath(new StoragePath(pathAndName));

        try (File file = openForReadOrNotFound(smbPath)) {
            long fileSize = execute("读取文件信息", smbPath, file::getLength);
            HttpRange requestRange = downloadRequest(true).range();
            RequestUtils.ByteRangeSegment segment = requestRange == null ? null : RequestUtils.resolveByteRangeSegment(requestRange, fileSize);
            if (segment != null && segment.length() <= 0) {
                rangeNotSatisfiable("bytes */" + fileSize);
                return null;
            }

            InputStream inputStream;
            if (segment != null && segment.length() <= DIRECT_READ_LIMIT) {
                byte[] bytes = new byte[(int) segment.length()];
                if (readAt(file, smbPath, segment.skip(), bytes, 0, bytes.length) != bytes.length) {
                    throw new EOFException("SMB 文件在请求的区间结束前已到达末尾");
                }
                inputStream = new ByteArrayInputStream(bytes);
            } else {
                inputStream = file.getInputStream();
                if (segment != null) {
                    // smbj 的文件流 skip 只移动读取偏移，不读取被跳过的数据。
                    inputStream.skip(segment.skip());
                    inputStream = BoundedInputStream.builder().setInputStream(inputStream).setMaxCount(segment.length()).get();
                }
            }
            RequestHolder.writeFile(inputStream, FileUtils.getName(pathAndName), fileSize, getEffectiveProxyLimitSpeed(), true, param.isProxyLinkForceDownload());
        }
        return null;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void consumeDownloadStream(String pathAndName, DownloadStreamConsumer consumer) throws Exception {
        FileUtils.checkPathSecurity(pathAndName);
        String smbPath = storagePath(new StoragePath(pathAndName));
        try (File file = openForReadOrNotFound(smbPath);
             InputStream inputStream = file.getInputStream()) {
            consumer.accept(inputStream);
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>读取器持有打开的文件句柄，按偏移直接读取，{@link RangeReader#close()} 时关闭句柄。</p>
     */
    @Override
    public RangeReader openRangeReader(String pathAndName) {
        FileUtils.checkPathSecurity(pathAndName);
        String smbPath = storagePath(new StoragePath(pathAndName));
        File file = openForReadOrNotFound(smbPath);
        return new RangeReader() {

            @Override
            public int read(long position, byte[] buffer, int offset, int length) throws IOException {
                return readAt(file, smbPath, position, buffer, offset, length);
            }

            @Override
            public void close() throws IOException {
                try {
                    file.close();
                } catch (SMBRuntimeException e) {
                    throw new IOException("SMB 关闭文件失败: " + smbPath + ", " + e.getMessage(), e);
                }
            }

        };
    }

    private static int readAt(File file, String smbPath, long position, byte[] buffer, int offset, int length) throws IOException {
        if (length == 0) {
            return 0;
        }
        int total = 0;
        try {
            while (total < length) {
                int read = file.read(buffer, position + total, offset + total, length - total);
                if (read <= 0) {
                    break;
                }
                total += read;
            }
        } catch (SMBRuntimeException e) {
            throw new IOException("SMB 按区间读取失败: " + smbPath + ", " + e.getMessage(), e);
        }
        return total == 0 ? -1 : total;
    }

    private File openForReadOrNotFound(String smbPath) {
        try {
            return connection.firstRequest(share -> openForRead(share, smbPath));
        } catch (SMBApiException e) {
            if (NOT_FOUND_STATUSES.contains(e.getStatus())) {
                throw new NotFoundAccessException(ErrorCode.BIZ_FILE_NOT_EXIST);
            }
            throw translate(e, "打开文件", smbPath);
        } catch (IOException | SMBRuntimeException e) {
            throw new SystemException("SMB 打开文件失败: " + smbPath + ", " + e.getMessage(), e);
        }
    }

    @Override
    public String getUploadUrl(String path, String name, Long size) {
        return super.getProxyUploadUrl(path, name);
    }

    @Override
    public void uploadFile(String pathAndName, InputStream inputStream, Long size) {
        FileUtils.checkPathSecurity(pathAndName);
        String smbPath = userPath(pathAndName);

        execute("上传文件", smbPath, () -> {
            try (File file = connection.firstRequest(share -> share.openFile(smbPath, EnumSet.of(AccessMask.GENERIC_WRITE),
                    EnumSet.of(FileAttributes.FILE_ATTRIBUTE_NORMAL), EnumSet.of(SMB2ShareAccess.FILE_SHARE_READ),
                    SMB2CreateDisposition.FILE_OVERWRITE_IF, null));
                 OutputStream outputStream = file.getOutputStream()) {
                inputStream.transferTo(outputStream);
            }
            return null;
        });
    }

    @Override
    public StorageSourceMetadata getStorageSourceMetadata() {
        StorageSourceMetadata storageSourceMetadata = new StorageSourceMetadata();
        storageSourceMetadata.setUploadType(StorageSourceMetadata.UploadType.PROXY);
        return storageSourceMetadata;
    }

    @Override
    public void destroy() {
        if (connection != null) {
            connection.close();
        }
    }

    private static Directory openNewDirectory(DiskShare share, String smbPath) {
        return share.openDirectory(smbPath, EnumSet.of(AccessMask.FILE_LIST_DIRECTORY, AccessMask.FILE_ADD_SUBDIRECTORY),
                EnumSet.of(FileAttributes.FILE_ATTRIBUTE_DIRECTORY), SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_CREATE, EnumSet.of(SMB2CreateOptions.FILE_DIRECTORY_FILE));
    }

    private static File openForRead(DiskShare share, String smbPath) {
        return share.openFile(smbPath, EnumSet.of(AccessMask.GENERIC_READ), null, SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OPEN, null);
    }

    /**
     * 打开文件或目录用于删除或重命名，两者都要求 DELETE 访问权限。
     * {@link DiskShare#openFile} 固定附加 FILE_NON_DIRECTORY_FILE，不能打开目录，目录须用 {@link DiskShare#openDirectory}。
     */
    private static DiskEntry openForDelete(DiskShare share, String smbPath, boolean folder) {
        EnumSet<AccessMask> access = EnumSet.of(AccessMask.DELETE, AccessMask.FILE_READ_ATTRIBUTES);
        if (folder) {
            return share.openDirectory(smbPath, access, null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN, null);
        }
        return share.openFile(smbPath, access, null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN, null);
    }

    private FileItemResult toFileItem(String name, boolean folder, long size, long lastWriteMillis, String folderPath) {
        FileItemResult fileItemResult = new FileItemResult();
        fileItemResult.setName(name);
        fileItemResult.setTime(new Date(lastWriteMillis));
        fileItemResult.setSize(folder ? null : size);
        fileItemResult.setType(folder ? FileTypeEnum.FOLDER : FileTypeEnum.FILE);
        fileItemResult.setPath(folderPath);
        fillFileItemDownloadUrl(fileItemResult, folderPath);
        return fileItemResult;
    }

    /**
     * 相对当前用户根目录的路径转为共享内路径。
     */
    private String userPath(String... parts) {
        return storagePath(toStoragePath(StringUtils.concat(parts)));
    }

    /**
     * 已含用户根目录的路径（下载入口的入参）转为共享内路径，只拼接基路径。
     */
    private String storagePath(StoragePath path) {
        return toSmbPath(StringUtils.concat(param.getBasePath(), path.value()));
    }

    private static String toSmbPath(String zfilePath) {
        return StringUtils.trimStartSlashes(StringUtils.trimEndSlashes(zfilePath)).replace('/', '\\');
    }

    private static String childPath(String parent, String name) {
        return parent.isEmpty() ? name : parent + "\\" + name;
    }

    private static boolean isSameOrDescendant(String path, String ancestor) {
        if (ancestor.isEmpty()) {
            return true;
        }
        return path.equalsIgnoreCase(ancestor)
                || (path.length() > ancestor.length()
                && path.regionMatches(true, 0, ancestor, 0, ancestor.length())
                && path.charAt(ancestor.length()) == '\\');
    }

    private static boolean isDotEntry(String name) {
        return ".".equals(name) || "..".equals(name);
    }

    private static boolean isDirectory(long fileAttributes) {
        return (fileAttributes & FileAttributes.FILE_ATTRIBUTE_DIRECTORY.getValue()) != 0;
    }

    private <T> T execute(String action, String smbPath, SmbCall<T> call) {
        return execute(action, smbPath, null, null, call);
    }

    /**
     * 执行一次 SMB 操作，把 smbj 异常转换为业务异常或系统异常并保留原始原因。
     *
     * @param   current
     *          多步操作正在处理的路径，非空时错误信息报告该路径而不是 {@code smbPath}
     * @param   partialNote
     *          多步操作失败时对已完成部分的说明
     */
    private <T> T execute(String action, String smbPath, AtomicReference<String> current, String partialNote, SmbCall<T> call) {
        try {
            return call.call();
        } catch (SMBApiException e) {
            RuntimeException translated = translate(e, action, current == null ? smbPath : current.get());
            throw partialNote == null ? translated : appendNote(translated, partialNote);
        } catch (BizException | SystemException e) {
            throw partialNote == null ? e : appendNote(e, partialNote);
        } catch (Exception e) {
            String failedPath = current == null ? smbPath : current.get();
            String message = "SMB " + action + "失败: " + failedPath + ", " + e.getMessage();
            throw new SystemException(partialNote == null ? message : message + "；" + partialNote, e);
        }
    }

    private static RuntimeException appendNote(RuntimeException e, String note) {
        if (e instanceof BizException bizException) {
            return new BizException(bizException, bizException.getMessage() + "；" + note);
        }
        return new SystemException(e.getMessage() + "；" + note, e);
    }

    private static RuntimeException translate(SMBApiException e, String action, String smbPath) {
        NtStatus status = e.getStatus();
        String location = ": " + (smbPath.isEmpty() ? "共享根目录" : smbPath);
        if (NOT_FOUND_STATUSES.contains(status)) {
            return new BizException(ErrorCode.BIZ_FILE_NOT_EXIST, ErrorCode.BIZ_FILE_NOT_EXIST.getMessage() + location, e);
        }
        if (status == NtStatus.STATUS_ACCESS_DENIED) {
            return new BizException(ErrorCode.BIZ_SMB_ACCESS_DENIED, ErrorCode.BIZ_SMB_ACCESS_DENIED.getMessage() + location, e);
        }
        if (status == NtStatus.STATUS_OBJECT_NAME_COLLISION) {
            return new BizException(ErrorCode.BIZ_FILE_ALREADY_EXIST, ErrorCode.BIZ_FILE_ALREADY_EXIST.getMessage() + location, e);
        }
        if (status == NtStatus.STATUS_DISK_FULL) {
            return new BizException(ErrorCode.BIZ_SMB_DISK_FULL, ErrorCode.BIZ_SMB_DISK_FULL.getMessage() + location, e);
        }
        return new SystemException("SMB " + action + "失败" + location + "，状态码: " + status + " (0x" + Long.toHexString(e.getStatusCode()) + ")", e);
    }

    @FunctionalInterface
    private interface SmbCall<T> {

        T call() throws Exception;

    }

}