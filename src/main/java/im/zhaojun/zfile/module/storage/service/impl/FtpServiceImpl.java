package im.zhaojun.zfile.module.storage.service.impl;

import im.zhaojun.zfile.module.storage.driver.StoragePath;
import cn.hutool.core.convert.Convert;
import cn.hutool.extra.ftp.Ftp;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.biz.FilePathSecurityBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.util.ArrayUtils;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.RequestHolder;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.constant.StorageSourceConnectionProperties;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.FtpParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.model.result.FilenameEncodingDetectResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import im.zhaojun.zfile.module.storage.service.base.FilenameEncodingDetectable;
import im.zhaojun.zfile.module.storage.support.encoding.FilenameEncodingDetector;
import im.zhaojun.zfile.module.storage.support.encoding.FilenameEncodingDetector.RawEntry;
import im.zhaojun.zfile.module.storage.support.ftp.FtpClientFactory;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.io.input.BoundedInputStream;
import org.apache.commons.lang3.function.FailableFunction;
import org.apache.commons.net.ProtocolCommandEvent;
import org.apache.commons.net.ProtocolCommandListener;
import org.apache.commons.net.ftp.FTPClient;
import org.apache.commons.net.ftp.FTPFile;
import org.apache.commons.pool2.impl.GenericObjectPool;
import org.apache.commons.pool2.impl.GenericObjectPoolConfig;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpRange;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;

/**
 * @author zhaojun
 */
@Service
@Slf4j
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class FtpServiceImpl extends AbstractProxyTransferService<FtpParam> implements FilenameEncodingDetectable {

    private static final int FTP_REPLY_PREVIEW_LENGTH = 200;

    private GenericObjectPool<Ftp> ftpClientPool;

    public static final String FTP_MODE_ACTIVE = "active";

    public static final String FTP_MODE_PASSIVE = "passive";

    @Override
    public void init() {
        Charset charset = Charset.forName(param.getEncoding());
        FtpClientFactory factory = createClientFactory(charset, StandardCharsets.UTF_8.equals(charset));
        GenericObjectPoolConfig<Ftp> config = new GenericObjectPoolConfig<>();
        config.setTestOnBorrow(true);
        config.setMaxWait(Duration.ofSeconds(StorageSourceConnectionProperties.DEFAULT_READ_TIMEOUT_SECONDS));
        ftpClientPool = new GenericObjectPool<>(factory, config);
    }

    private FtpClientFactory createClientFactory(Charset charset, boolean requestUtf8Filenames) {
        return new FtpClientFactory(param.getHost(), param.getPort(), param.getUsername(), param.getPassword(), charset,
                requestUtf8Filenames, param.getFtpMode(), param.getFtpProtocol());
    }

    /**
     * 检测连接与选用 UTF-8 时一样请求 UTF-8 文件名：服务端因此改用 UTF-8 时检测结果为 UTF-8，与保存后的实际连接一致。
     */
    @Override
    public FilenameEncodingDetectResult detectFilenameEncoding() throws Exception {
        Ftp ftp = createClientFactory(StandardCharsets.ISO_8859_1, true).create();
        try {
            return FilenameEncodingDetector.detect(param.getBasePath(), path -> Arrays.stream(ftp.lsFiles(path))
                    .map(file -> new RawEntry(file.getName(), file.isDirectory()))
                    .toList());
        } finally {
            try {
                ftp.close();
            } catch (IOException e) {
                log.warn("关闭 FTP 编码检测连接失败", e);
            }
        }
    }

    public Ftp getClientFromPool() {
        try {
            return ftpClientPool.borrowObject();
        } catch (NoSuchElementException e) {
            throw new BizException(ErrorCode.BIZ_FTP_CLIENT_POOL_FULL);
        } catch (Exception e) {
            throw new SystemException(e);
        }
    }

    /**
     * 借出连接执行操作，操作完成或抛出异常后都归还连接池。
     */
    private <T, E extends Exception> T withClient(FailableFunction<Ftp, T, E> action) throws E {
        Ftp ftp = getClientFromPool();
        try {
            return action.apply(ftp);
        } finally {
            ftpClientPool.returnObject(ftp);
        }
    }

    /**
     * 释放下载传输使用的连接：invalidate 为 true（传输命令未正常结束，连接状态不确定）时销毁连接，否则归还。
     * 归还或销毁失败只记录日志，不覆盖下载结果或下载异常。
     */
    private void releaseTransferClient(Ftp ftp, boolean invalidate) {
        try {
            if (invalidate) {
                ftpClientPool.invalidateObject(ftp);
            } else {
                ftpClientPool.returnObject(ftp);
            }
        } catch (Exception e) {
            log.warn("归还或销毁 FTP 连接失败", e);
        }
    }

    @Override
    public List<FileItemResult> fileList(String folderPath) throws IOException {
        FileUtils.checkPathSecurity(folderPath);

        return withClient(ftp -> {
            String fullPath = resolveFtpPath(toStoragePath(folderPath));
            FTPFile[] ftpFiles = ftp.lsFiles(fullPath);
            List<FileItemResult> fileItemList = new ArrayList<>();

            for (FTPFile ftpFile : ftpFiles) {
                if (Arrays.asList(".", "..").contains(ftpFile.getName())) {
                    continue;
                }
                FileItemResult fileItemResult = ftpFileToFileItem(ftpFile, folderPath);
                fileItemList.add(fileItemResult);
            }
            return fileItemList;
        });
    }


    @Override
    public FileItemResult getFileItem(String pathAndName) {
        FileUtils.checkPathSecurity(pathAndName);

        return withClient(ftp -> {
            String folderPath = FileUtils.getParentPath(pathAndName);
            String fullPath = resolveFtpPath(toStoragePath(folderPath));
            FTPFile[] ftpFiles = ftp.lsFiles(fullPath);

            if (ArrayUtils.isEmpty(ftpFiles)) {
                return null;
            }

            String fileName = FileUtils.getName(pathAndName);

            for (FTPFile ftpFile : ftpFiles) {
                if (Objects.equals(ftpFile.getName(), fileName)) {
                    return ftpFileToFileItem(ftpFile, folderPath);
                }
            }
            return null;
        });
    }


    @Override
    public boolean newFolder(String path, String name) {
        FileUtils.checkPathSecurity(path);
        FileUtils.checkNameSecurity(name);

        String fullPath = resolveFtpPath(toStoragePath(path, name));
        return withClient(ftp -> {
            boolean success = ftp.mkdir(fullPath);
            logFtpWriteFailure(ftp, success, "MKD", fullPath);
            return success;
        });
    }


    @Override
    public boolean deleteFile(String path, String name) {
        FileUtils.checkPathSecurity(path);
        FileUtils.checkNameSecurity(name);

        String fullPath = resolveFtpPath(toStoragePath(path, name));
        return withClient(ftp -> {
            boolean success = ftp.delFile(fullPath);
            logFtpWriteFailure(ftp, success, "DELE", fullPath);
            return success;
        });
    }


    @Override
    public boolean deleteFolder(String path, String name) {
        FileUtils.checkPathSecurity(path);
        FileUtils.checkNameSecurity(name);

        String fullPath = resolveFtpPath(toStoragePath(path, name));
        return withClient(ftp -> {
            boolean success = ftp.delDir(fullPath);
            logFtpWriteFailure(ftp, success, "RMD", fullPath);
            return success;
        });
    }


    @Override
    public boolean renameFile(String path, String name, String newName) {
        return moveFile(path, name, path, newName);
    }


    @Override
    public boolean renameFolder(String path, String name, String newName) {
        return renameFile(path, name, newName);
    }


    @Override
    public String getDownloadUrl(String pathAndName) {
        FileUtils.checkPathSecurity(pathAndName);
        return super.getDownloadUrl(pathAndName);
    }



    @Override
    public ResponseEntity<Resource> downloadToStream(String pathAndName) throws IOException {
        String fullPath = resolveFtpPath(new StoragePath(pathAndName));
        boolean enableRange = isEffectiveEnableRange(param.isEnableRange(), false);
        HttpRange range = downloadRequest(enableRange).range();
        Ftp ftp = getClientFromPool();
        boolean invalidate = false;
        try {
            FTPClient client = ftp.getClient();
            Long size = enableRange ? Convert.toLong(client.getSize(fullPath), null) : null;
            long start = range == null || size == null ? 0 : range.getRangeStart(size);
            if (range != null && size != null && start >= size) {
                rangeNotSatisfiable("bytes */" + size);
                return null;
            }

            InputStream source;
            if (start > 0) {
                invalidate = true;
                LastCommandListener lastCommand = new LastCommandListener();
                client.addProtocolCommandListener(lastCommand);
                try {
                    client.setRestartOffset(start);
                    source = client.retrieveFileStream(fullPath);
                    if (source == null && "REST".equalsIgnoreCase(lastCommand.command)) {
                        // 只在服务端拒绝定位时回退，RETR 本身失败不能重试为整文件下载。
                        client.setRestartOffset(0);
                        start = 0;
                        source = client.retrieveFileStream(fullPath);
                    }
                } finally {
                    client.removeProtocolCommandListener(lastCommand);
                }
            } else {
                source = client.retrieveFileStream(fullPath);
            }
            if (source == null) {
                throw new BizException(ErrorCode.BIZ_FILE_NOT_EXIST);
            }
            invalidate = true;
            long limit = range != null && size != null ? range.getRangeEnd(size) - start + 1 : -1;
            var body = BoundedInputStream.builder().setInputStream(source).setMaxCount(limit).get();
            RequestHolder.writeFile(body, FileUtils.getName(fullPath), size, getEffectiveProxyLimitSpeed(),
                    start > 0, param.isProxyLinkForceDownload());

            // 提前结束 RETR 后控制连接可能残留多条应答，不能让下次下载复用。
            if (size == null || body.getCount() == size - start) {
                try {
                    invalidate = !client.completePendingCommand();
                } catch (IOException e) {
                    log.warn("FTP 下载命令收尾失败，连接将被移出连接池. path: {}", fullPath, e);
                }
            }
        } finally {
            releaseTransferClient(ftp, invalidate);
        }
        return null;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void consumeDownloadStream(String pathAndName, DownloadStreamConsumer consumer) throws Exception {
        Ftp ftp = null;
        boolean invalidateFtpClient = false;
        String fullPath = resolveFtpPath(new StoragePath(pathAndName));
        try {
            ftp = getClientFromPool();
            InputStream inputStream = ftp.getClient().retrieveFileStream(fullPath);
            if (inputStream == null) {
                throw new BizException(ErrorCode.BIZ_FILE_NOT_EXIST);
            }
            Exception transferException = null;
            try (inputStream) {
                consumer.accept(inputStream);
            } catch (Exception e) {
                transferException = e;
                throw e;
            } finally {
                boolean commandCompleted;
                try {
                    commandCompleted = ftp.getClient().completePendingCommand();
                } catch (IOException e) {
                    invalidateFtpClient = true;
                    log.warn("FTP 内部下载命令收尾失败, 连接将被移出连接池. path: {}", fullPath, e);
                    if (transferException != null) {
                        transferException.addSuppressed(e);
                        commandCompleted = true;
                    } else {
                        throw e;
                    }
                }
                if (!commandCompleted) {
                    invalidateFtpClient = true;
                    log.warn("FTP 内部下载命令未正常结束, 连接将被移出连接池. path: {}", fullPath);
                    IOException commandException = new IOException("FTP 内部下载命令未正常结束: " + fullPath);
                    if (transferException != null) {
                        transferException.addSuppressed(commandException);
                    } else {
                        throw commandException;
                    }
                }
            }
        } finally {
            if (ftp != null) {
                releaseTransferClient(ftp, invalidateFtpClient);
            }
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>每次读取借出一个连接，用 REST 指定起始位置后执行 RETR，读满 {@code length} 字节后关闭数据连接。
     * 提前关闭的传输没有正常结束，控制连接上可能还有未读取的应答，这类连接直接销毁；
     * 只有读到文件末尾且传输命令正常结束的连接才归还连接池。</p>
     *
     * <p>服务端拒绝 REST 时 RETR 不会执行，读取以 {@link RangeReadUnsupportedException} 失败，不会从文件开头读取；
     * RETR 被拒绝（如文件不存在）时以普通 IOException 失败。
     * 打开时用 SIZE 获取文件大小，起始位置不小于文件大小时不发送请求、直接返回 -1，
     * 避免部分服务端对越界的 REST 返回错误；服务端不支持 SIZE 时按服务端的实际应答处理。</p>
     */
    @Override
    public RangeReader openRangeReader(String pathAndName) throws IOException {
        String fullPath = resolveFtpPath(new StoragePath(pathAndName));
        Long fileSize = withClient(ftp -> Convert.toLong(ftp.getClient().getSize(fullPath), null));
        return new RangeReader() {

            @Override
            public int read(long position, byte[] buffer, int offset, int length) throws IOException {
                if (length == 0) {
                    return 0;
                }
                if (fileSize != null && position >= fileSize) {
                    return -1;
                }
                return readRangeAfterRestart(fullPath, position, buffer, offset, length);
            }

            @Override
            public void close() {
            }

        };
    }

    private int readRangeAfterRestart(String fullPath, long position, byte[] buffer, int offset, int length)
            throws IOException {
        Ftp ftp = getClientFromPool();
        FTPClient client = ftp.getClient();
        LastCommandListener lastCommand = new LastCommandListener();
        boolean invalidate = true;
        client.addProtocolCommandListener(lastCommand);
        try {
            client.setRestartOffset(position);
            InputStream inputStream = client.retrieveFileStream(fullPath);
            if (inputStream == null) {
                // REST 或 RETR 被拒绝时没有打开数据连接，应答已读取完毕，连接可以继续使用
                invalidate = false;
                String message = "FTP 按区间读取失败: " + fullPath + ", 起始位置: " + position + ", 服务端应答: "
                        + sanitizeFtpReply(client.getReplyString());
                if ("REST".equalsIgnoreCase(lastCommand.command)) {
                    throw new RangeReadUnsupportedException(message);
                }
                throw new IOException(message);
            }
            int read;
            boolean reachedEnd;
            try (inputStream) {
                read = inputStream.readNBytes(buffer, offset, length);
                reachedEnd = read < length || inputStream.read() == -1;
            }
            if (reachedEnd) {
                invalidate = !client.completePendingCommand();
            }
            return read == 0 ? -1 : read;
        } finally {
            client.removeProtocolCommandListener(lastCommand);
            releaseTransferClient(ftp, invalidate);
        }
    }

    /**
     * 记录最近发送的命令：RETR 打开失败时，commons-net 不区分是 REST 还是 RETR 被拒绝，需要据此判断。
     */
    private static final class LastCommandListener implements ProtocolCommandListener {

        private String command;

        @Override
        public void protocolCommandSent(ProtocolCommandEvent event) {
            command = event.getCommand();
        }

        @Override
        public void protocolReplyReceived(ProtocolCommandEvent event) {
        }

    }

    @Override
    public String getUploadUrl(String path, String name, Long size) {
        FileUtils.checkPathSecurity(path, name);
        return super.getProxyUploadUrl(path, name);
    }


    @Override
    public void uploadFile(String pathAndName, InputStream inputStream, Long size) {
        FileUtils.checkPathSecurity(pathAndName);

        String fullPath = resolveFtpPath(toStoragePath(pathAndName));
        String fileName = FileUtils.getName(pathAndName);
        String folderName = FileUtils.getParentPath(fullPath);

        withClient(ftp -> {
            boolean success = ftp.upload(folderName, fileName, inputStream);
            if (!success) {
                logFtpWriteFailure(ftp, false, "STOR", fullPath);
                int replyCode = ftp.getClient().getReplyCode();
                throw new BizException(ErrorCode.BIZ_UPLOAD_FILE_ERROR,
                        "FTP 上传文件失败，服务端响应码: " + replyCode);
            }
            return null;
        });
    }

    @Override
    public boolean copyFile(String path, String name, String targetPath, String targetName) {
        throw new BizException(ErrorCode.BIZ_UNSUPPORTED_OPERATION);
    }

    @Override
    public boolean copyFolder(String path, String name, String targetPath, String targetName) {
        throw new BizException(ErrorCode.BIZ_UNSUPPORTED_OPERATION);
    }

    @Override
    public boolean moveFile(String path, String name, String targetPath, String targetName) {
        FileUtils.checkPathSecurity(path, targetPath);
        FileUtils.checkNameSecurity(name, targetName);

        String srcPath = resolveFtpPath(toStoragePath(path, name));
        String distPath = resolveFtpPath(toStoragePath(targetPath, targetName));

        try {
            return withClient(ftp -> {
                boolean success = ftp.getClient().rename(srcPath, distPath);
                logFtpWriteFailure(ftp, success, "RNFR/RNTO", srcPath + " -> " + distPath);
                return success;
            });
        } catch (IOException e) {
            throw new SystemException(e);
        }
    }

    @Override
    public boolean moveFolder(String path, String name, String targetPath, String targetName) {
        return moveFile(path, name, targetPath, targetName);
    }

    private void logFtpWriteFailure(Ftp ftp, boolean success, String command, String path) {
        if (success) {
            return;
        }
        int replyCode = ftp.getClient().getReplyCode();
        String replySummary = sanitizeFtpReply(ftp.getClient().getReplyString());
        log.warn("FTP 写操作失败, storageId: {}, storageName: {}, encoding: {}, mode: {}, command: {}, "
                        + "path: {}, replyCode: {}, reply: {}",
                storageId, getName(), param.getEncoding(), param.getFtpMode(), command, path, replyCode, replySummary);
    }

    private String sanitizeFtpReply(String reply) {
        if (StringUtils.isBlank(reply)) {
            return "无响应详情";
        }
        String sanitized = LogSanitizer.sanitizeAuditMessage(reply)
                .replace('\r', ' ')
                .replace('\n', ' ')
                .trim();
        if (sanitized.length() <= FTP_REPLY_PREVIEW_LENGTH) {
            return sanitized;
        }
        return sanitized.substring(0, FTP_REPLY_PREVIEW_LENGTH) + "...";
    }

    private String resolveFtpPath(StoragePath path) {
        String basePath = FilenameUtils.normalize(StringUtils.concat(param.getBasePath()), true);
        String fullPath = FilenameUtils.normalize(StringUtils.concat(param.getBasePath(), path.value()), true);
        if (basePath == null || fullPath == null) {
            throw new FilePathSecurityBizException(path.value());
        }
        String root = StringUtils.trimEndSlashes(basePath);
        if (!fullPath.equals(root) && !fullPath.startsWith(root + StringUtils.SLASH)) {
            throw new FilePathSecurityBizException(path.value());
        }
        return fullPath;
    }

    private FileItemResult ftpFileToFileItem(FTPFile ftpFile, String folderPath) {
        FileItemResult fileItemResult = new FileItemResult();
        fileItemResult.setName(ftpFile.getName());
        fileItemResult.setSize(ftpFile.getSize());
        fileItemResult.setTime(ftpFile.getTimestamp().getTime());
        fileItemResult.setType(ftpFile.isDirectory() ? FileTypeEnum.FOLDER : FileTypeEnum.FILE);
        fileItemResult.setPath(folderPath);
        fillFileItemDownloadUrl(fileItemResult, folderPath);
        return fileItemResult;
    }

    @Override
    public StorageSourceMetadata getStorageSourceMetadata() {
        StorageSourceMetadata storageSourceMetadata = new StorageSourceMetadata();
        storageSourceMetadata.setUploadType(StorageSourceMetadata.UploadType.PROXY);
        storageSourceMetadata.setSupportCopyFile(false);
        storageSourceMetadata.setSupportCopyFolder(false);
        return storageSourceMetadata;
    }

    public StorageTypeEnum getStorageTypeEnum() {
        return StorageTypeEnum.FTP;
    }

    @Override
    public void destroy() {
        if (ftpClientPool != null) {
            ftpClientPool.close();
        }
    }

}