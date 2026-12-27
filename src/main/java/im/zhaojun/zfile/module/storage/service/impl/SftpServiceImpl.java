package im.zhaojun.zfile.module.storage.service.impl;

import im.zhaojun.zfile.module.storage.driver.StoragePath;
import cn.hutool.extra.ssh.Sftp;
import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.SftpATTRS;
import com.jcraft.jsch.SftpException;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.core.util.*;
import im.zhaojun.zfile.module.storage.constant.StorageSourceConnectionProperties;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.SftpParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.model.result.FilenameEncodingDetectResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import im.zhaojun.zfile.module.storage.service.base.FilenameEncodingDetectable;
import im.zhaojun.zfile.module.storage.support.encoding.FilenameEncodingDetector;
import im.zhaojun.zfile.module.storage.support.encoding.FilenameEncodingDetector.RawEntry;
import im.zhaojun.zfile.module.storage.support.sftp.SFtpClientFactory;
import im.zhaojun.zfile.module.storage.support.sftp.SftpHostKeyRecorder;
import im.zhaojun.zfile.module.storage.support.sftp.SftpHostKeyVerifier;
import org.apache.commons.io.input.BoundedInputStream;
import org.apache.commons.lang3.function.FailableFunction;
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
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.NoSuchElementException;

/**
 * @author zhaojun
 */
@Service
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class SftpServiceImpl extends AbstractProxyTransferService<SftpParam> implements FilenameEncodingDetectable {

    private GenericObjectPool<Sftp> sftpClientPool;

    @jakarta.annotation.Resource
    private SftpHostKeyRecorder sftpHostKeyRecorder;

    /**
     * 连接池和文件名编码检测共用，检测连接同样校验并可首次记录主机密钥。
     */
    private SftpHostKeyVerifier hostKeyVerifier;

    private String remotePath(StoragePath path) {
        return StringUtils.concat(param.getBasePath(), path.value());
    }

    @Override
    public void init() {
        hostKeyVerifier = param.isVerifyHostKey()
                ? new SftpHostKeyVerifier(param.getHost(), param.getPort(), param.getHostKey(),
                        hostKey -> sftpHostKeyRecorder.record(storageId, hostKey))
                : null;
        SFtpClientFactory factory = createClientFactory(Charset.forName(param.getEncoding()));
        GenericObjectPoolConfig<Sftp> config = new GenericObjectPoolConfig<>();
        config.setTestOnBorrow(true);
        config.setMaxTotal(param.getMaxConnections());
        // 2 分钟没有使用则进行回收
        config.setMinEvictableIdleDuration(Duration.ofMinutes(2));
        config.setMaxWait(Duration.ofSeconds(StorageSourceConnectionProperties.DEFAULT_READ_TIMEOUT_SECONDS));
        sftpClientPool = new GenericObjectPool<>(factory, config);
    }

    private SFtpClientFactory createClientFactory(Charset charset) {
        return new SFtpClientFactory(param.getHost(), param.getPort(), param.getUsername(), param.getPassword(),
                param.getPrivateKey(), param.getPassphrase(), charset, hostKeyVerifier);
    }

    @Override
    public FilenameEncodingDetectResult detectFilenameEncoding() throws Exception {
        Sftp sftp = createClientFactory(StandardCharsets.ISO_8859_1).create();
        try {
            return FilenameEncodingDetector.detect(param.getBasePath(), path -> sftp.lsEntries(path).stream()
                    .map(entry -> new RawEntry(entry.getFilename(), entry.getAttrs().isDir()))
                    .toList());
        } finally {
            sftp.close();
        }
    }

    public Sftp getClientFromPool() {
        try {
            return sftpClientPool.borrowObject();
        } catch (NoSuchElementException e) {
            throw new BizException(ErrorCode.BIZ_SFTP_CLIENT_POOL_FULL);
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new SystemException(e);
        }
    }

    /**
     * 借出连接执行操作，操作完成或抛出异常后都归还连接池。
     */
    private <T, E extends Exception> T withClient(FailableFunction<Sftp, T, E> action) throws E {
        Sftp sftp = getClientFromPool();
        try {
            return action.apply(sftp);
        } finally {
            sftpClientPool.returnObject(sftp);
        }
    }

    @Override
    public List<FileItemResult> fileList(String folderPath) throws Exception {
        FileUtils.checkPathSecurity(folderPath);

        List<FileItemResult> result = new ArrayList<>();

        return withClient(sftp -> {
            String fullPath = remotePath(toStoragePath(folderPath));
            List<ChannelSftp.LsEntry> entryList = sftp.lsEntries(fullPath);
            for (ChannelSftp.LsEntry sftpEntry : entryList) {
                FileItemResult fileItemResult = sftpEntryToFileItem(sftpEntry, folderPath);
                result.add(fileItemResult);
            }
            return result;
        });
    }


    @Override
    public StorageTypeEnum getStorageTypeEnum() {
        return StorageTypeEnum.SFTP;
    }


    private SftpATTRS stat(StoragePath path) {
        String fullPath = remotePath(path);
        try {
            return withClient(sftp -> sftp.getClient().stat(fullPath));
        } catch (SftpException e) {
            if (e.id == ChannelSftp.SSH_FX_NO_SUCH_FILE) {
                return null;
            }
            throw new SystemException("SFTP 读取文件信息失败: " + fullPath, e);
        }
    }

    @Override
    public FileItemResult getFileItem(String pathAndName) {
        SftpATTRS attrs = stat(toStoragePath(pathAndName));
        return attrs == null ? null : sftpAttrsToFileItem(FileUtils.getName(pathAndName), attrs, FileUtils.getParentPath(pathAndName));
    }

    @Override
    public boolean newFolder(String path, String name) {
        FileUtils.checkPathSecurity(path);
        FileUtils.checkNameSecurity(name);

        return withClient(sftp -> {
            sftp.mkdir(remotePath(toStoragePath(path, name)));
            return true;
        });
    }


    @Override
    public boolean deleteFile(String path, String name) {
        FileUtils.checkPathSecurity(path);
        FileUtils.checkNameSecurity(name);

        return withClient(sftp -> sftp.delFile(remotePath(toStoragePath(path, name))));
    }


    @Override
    public boolean deleteFolder(String path, String name) {
        FileUtils.checkPathSecurity(path);
        FileUtils.checkNameSecurity(name);

        return withClient(sftp -> sftp.delDir(remotePath(toStoragePath(path, name))));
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

        try {
            return withClient(sftp -> {
                String srcPath = remotePath(toStoragePath(path, name));
                String distPath = remotePath(toStoragePath(targetPath, targetName));
                sftp.getClient().rename(srcPath, distPath);
                return true;
            });
        } catch (SftpException e) {
            throw new SystemException(e);
        }
    }

    @Override
    public boolean moveFolder(String path, String name, String targetPath, String targetName) {
        return moveFile(path, name, targetPath, targetName);
    }


    @Override
    public boolean renameFile(String path, String name, String newName) {
        FileUtils.checkPathSecurity(path);
        FileUtils.checkNameSecurity(name, newName);

        try {
            return withClient(sftp -> {
                String srcPath = remotePath(toStoragePath(path, name));
                String distPath = remotePath(toStoragePath(path, newName));
                sftp.getClient().rename(srcPath, distPath);
                return true;
            });
        } catch (SftpException e) {
            throw new SystemException(e);
        }
    }


    @Override
    public boolean renameFolder(String path, String name, String newName) {
        return renameFile(path, name, newName);
    }


    @Override
    public ResponseEntity<Resource> downloadToStream(String pathAndName) throws Exception {
        StoragePath path = new StoragePath(pathAndName);
        SftpATTRS attrs = stat(path);
        if (attrs == null || attrs.isDir()) {
            throw new NotFoundAccessException(ErrorCode.BIZ_FILE_NOT_EXIST);
        }

        long fileSize = attrs.getSize();
        String fullPath = remotePath(path);
        String fileName = FileUtils.getName(fullPath);

        // 根据请求头中的 Range 参数, 计算要跳过的字节数与本段长度(均为 long, 避免大文件 int 强转溢出).
        HttpRange requestRange = downloadRequest(true).range();
        RequestUtils.ByteRangeSegment segment = requestRange == null ? null : RequestUtils.resolveByteRangeSegment(requestRange, fileSize);
        if (segment != null && segment.length() <= 0) {
            rangeNotSatisfiable("bytes */" + fileSize);
            return null;
        }

        return withClient(sftp -> {
            InputStream inputStream = sftp.getClient().get(fullPath, null, segment == null ? 0 : segment.skip());
            // SFTP 按偏移读取返回的是 skip→EOF 全部内容, 分段 Range 请求需按段长度截断,
            // 否则 body 会超过声明的 Content-Length, 造成响应体与响应头不一致.
            if (segment != null) {
                inputStream = BoundedInputStream.builder().setInputStream(inputStream).setMaxCount(segment.length()).get();
            }
            RequestHolder.writeFile(inputStream, fileName, fileSize, getEffectiveProxyLimitSpeed(), true, param.isProxyLinkForceDownload());
            return null;
        });
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void consumeDownloadStream(String pathAndName, DownloadStreamConsumer consumer) throws Exception {
        String fullPath = remotePath(new StoragePath(pathAndName));
        withClient(sftp -> {
            try (InputStream inputStream = sftp.getClient().get(fullPath)) {
                consumer.accept(inputStream);
            }
            return null;
        });
    }


    /**
     * {@inheritDoc}
     *
     * <p>每次读取借出一个连接，按偏移打开文件流，读满 {@code length} 字节或到达文件末尾后关闭流并归还连接，
     * 读取器本身不长期占用连接。</p>
     */
    @Override
    public RangeReader openRangeReader(String pathAndName) {
        FileUtils.checkPathSecurity(pathAndName);
        String fullPath = remotePath(new StoragePath(pathAndName));
        return new RangeReader() {

            @Override
            public int read(long position, byte[] buffer, int offset, int length) throws IOException {
                if (length == 0) {
                    return 0;
                }
                return withClient(sftp -> {
                    try (InputStream inputStream = sftp.getClient().get(fullPath, null, position)) {
                        int read = inputStream.readNBytes(buffer, offset, length);
                        return read == 0 ? -1 : read;
                    } catch (SftpException e) {
                        throw new IOException("SFTP 按区间读取失败: " + fullPath + ", " + e.getMessage(), e);
                    }
                });
            }

            @Override
            public void close() {
            }

        };
    }

    @Override
    public String getUploadUrl(String path, String name, Long size) {
        return super.getProxyUploadUrl(path, name);
    }


    @Override
    public void uploadFile(String pathAndName, InputStream inputStream, Long size) {
        FileUtils.checkPathSecurity(pathAndName);

        String fullPath = remotePath(toStoragePath(pathAndName));
        String fileName = FileUtils.getName(pathAndName);
        String folderName = FileUtils.getParentPath(fullPath);
        withClient(sftp -> sftp.upload(folderName, fileName, inputStream));
    }


    public FileItemResult sftpEntryToFileItem(ChannelSftp.LsEntry sftpEntry, String folderPath) {
        return sftpAttrsToFileItem(sftpEntry.getFilename(), sftpEntry.getAttrs(), folderPath);
    }

    private FileItemResult sftpAttrsToFileItem(String name, SftpATTRS attrs, String folderPath) {
        FileItemResult fileItemResult = new FileItemResult();
        fileItemResult.setName(name);
        fileItemResult.setTime(new Date(attrs.getMTime() * 1000L));
        fileItemResult.setSize(attrs.isDir() ? null : attrs.getSize());
        fileItemResult.setType(attrs.isDir() ? FileTypeEnum.FOLDER : FileTypeEnum.FILE);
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

    @Override
    public void destroy() {
        if (sftpClientPool != null) {
            sftpClientPool.close();
        }
    }

}