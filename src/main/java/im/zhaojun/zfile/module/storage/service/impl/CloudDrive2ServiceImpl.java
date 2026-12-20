package im.zhaojun.zfile.module.storage.service.impl;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.RequestHolder;
import im.zhaojun.zfile.core.util.RequestUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.annotation.FileOperatorCheck;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.storage.driver.StorageBrowser.Entry;
import im.zhaojun.zfile.module.storage.driver.StoragePath;
import im.zhaojun.zfile.module.storage.driver.clouddrive2.CloudDrive2Driver;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.CloudDrive2Param;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseDirectory;
import im.zhaojun.zfile.module.storage.service.upload.UploadConflictStrategyContext;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRange;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.List;

@Service
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class CloudDrive2ServiceImpl extends AbstractProxyTransferService<CloudDrive2Param> {

    private CloudDrive2Driver driver;

    @Override
    public void init() {
        driver = new CloudDrive2Driver(param.getUrl(), param.getToken(), param.getBasePath(),
                param.isRedirectMode() ? param.getCloudDrive2PublicUrl() : null);
    }

    @Override
    public void destroy() {
        if (driver != null) {
            driver.close();
        }
    }

    @Override
    public StorageTypeEnum getStorageTypeEnum() {
        return StorageTypeEnum.CLOUD_DRIVE2;
    }

    @Override
    public StorageSourceMetadata getStorageSourceMetadata() {
        StorageSourceMetadata metadata = new StorageSourceMetadata();
        metadata.setUploadType(StorageSourceMetadata.UploadType.PROXY);
        return metadata;
    }

    @Override
    public List<FileItemResult> fileList(String visibleFolderPath) {
        return listForBrowse(new BrowseDirectory(getCurrentUserBasePath(), visibleFolderPath));
    }

    @Override
    public List<FileItemResult> listForBrowse(BrowseDirectory directory) {
        return list(directory, shouldGenerateFileDownloadUrl());
    }

    @Override
    @FileOperatorCheck(FileOperatorTypeEnum.AVAILABLE)
    public List<FileItemResult> listMetadataForBrowse(BrowseDirectory directory) {
        return list(directory, false);
    }

    private List<FileItemResult> list(BrowseDirectory directory, boolean issueUrls) {
        StoragePath path = directory.getStoragePath();
        return toFileList(driver.list(path, StorageContextFlag.FOLDERS_ONLY.isActive()),
                directory.getVisiblePath(), path, issueUrls);
    }

    @Override
    public FileItemResult getFileItem(String visiblePath) {
        StoragePath path = toStoragePath(visiblePath);
        Entry entry = driver.stat(path);
        if (entry == null) {
            return null;
        }
        FileItemResult item = toFileItem(entry, FileUtils.getParentPath(visiblePath));
        if (entry.type() == FileTypeEnum.FILE && shouldGenerateFileDownloadUrl()) {
            item.setUrl(getDownloadUrl(path.value()));
        }
        return item;
    }

    private static void checkNames(String... names) {
        for (String name : names) {
            if (StringUtils.isBlank(name)) {
                throw new BizException(ErrorCode.BIZ_INVALID_FILE_NAME);
            }
        }
        FileUtils.checkNameSecurity(names);
    }

    @Override
    public boolean newFolder(String path, String name) {
        checkNames(name);
        driver.createDirectory(toStoragePath(path, name));
        return true;
    }

    @Override
    public boolean deleteFile(String path, String name) {
        checkNames(name);
        driver.delete(toStoragePath(path, name));
        return true;
    }

    @Override
    public boolean deleteFolder(String path, String name) {
        return deleteFile(path, name);
    }

    @Override
    public boolean renameFile(String path, String name, String newName) {
        checkNames(name, newName);
        driver.rename(toStoragePath(path, name), newName, UploadConflictStrategyContext.requiresConditionalCreate());
        return true;
    }

    @Override
    public boolean renameFolder(String path, String name, String newName) {
        return renameFile(path, name, newName);
    }

    @Override
    public boolean copyFile(String path, String name, String targetPath, String targetName) {
        return transfer(path, name, targetPath, targetName, true);
    }

    @Override
    public boolean copyFolder(String path, String name, String targetPath, String targetName) {
        return copyFile(path, name, targetPath, targetName);
    }

    @Override
    public boolean moveFile(String path, String name, String targetPath, String targetName) {
        return transfer(path, name, targetPath, targetName, false);
    }

    @Override
    public boolean moveFolder(String path, String name, String targetPath, String targetName) {
        return moveFile(path, name, targetPath, targetName);
    }

    private boolean transfer(String path, String name, String targetPath, String targetName, boolean copy) {
        checkNames(name, targetName);
        String root = getCurrentUserBasePath();
        driver.transfer(StoragePath.resolve(root, StringUtils.concat(path, name)),
                StoragePath.resolve(root, StringUtils.concat(targetPath, targetName)),
                copy, UploadConflictStrategyContext.requiresConditionalCreate());
        return true;
    }

    @Override
    public boolean isProxyDownloadEnabled() {
        return !param.isRedirectMode();
    }

    @Override
    protected boolean isDirectDownloadUrlPermanent() {
        return false;
    }

    @Override
    public String getDownloadUrl(String pathAndName) {
        if (isProxyDownloadEnabled()) {
            return getProxyDownloadUrl(pathAndName);
        }
        return driver.directDownloadUri(new StoragePath(pathAndName)).toASCIIString();
    }

    @Override
    public String getUploadUrl(String path, String name, Long size) {
        return getProxyUploadUrl(path, name);
    }

    @Override
    public void uploadFile(String visiblePath, InputStream inputStream, Long size) throws IOException {
        driver.write(toStoragePath(visiblePath), inputStream, size, UploadConflictStrategyContext.requiresConditionalCreate());
    }

    @Override
    public ResponseEntity<Resource> downloadToStream(String pathAndName) throws IOException {
        HttpRange range = RequestUtils.getRequestRange(RequestHolder.getRequest());
        download(driver.downloadUri(new StoragePath(pathAndName)), range,
                (status, contentRange, total, body) -> {
                    if (status == 416) {
                        RequestHolder.getResponse().setStatus(416);
                        if (contentRange != null) {
                            RequestHolder.getResponse().setHeader(HttpHeaders.CONTENT_RANGE, contentRange);
                        }
                        return null;
                    }
                    if (status == 206 && (range == null || total <= 0 || contentRange == null
                            || !contentRange.equals("bytes " + range.getRangeStart(total) + "-" + range.getRangeEnd(total) + "/" + total))) {
                        throw new RangeReadUnsupportedException("CloudDrive2 返回的下载区间与请求不一致");
                    }
                    RequestHolder.writeFile(body, FileUtils.getName(pathAndName), total, getEffectiveProxyLimitSpeed(),
                            status == 206 || range == null, param.isProxyLinkForceDownload());
                    return null;
                });
        return null;
    }

    @Override
    public void consumeDownloadStream(String pathAndName, DownloadStreamConsumer consumer) throws IOException {
        download(driver.downloadUri(new StoragePath(pathAndName)), null, (status, contentRange, length, body) -> {
            consumer.accept(body);
            return null;
        });
    }

    @Override
    public RangeReader openRangeReader(String pathAndName) {
        URI uri = driver.downloadUri(new StoragePath(pathAndName));
        return new RangeReader() {

            @Override
            public int read(long position, byte[] buffer, int offset, int length) throws IOException {
                if (length == 0) {
                    return 0;
                }
                return download(uri, HttpRange.createByteRange(position, position + length - 1), (status, contentRange, _, body) ->
                        readRangeResponse(status, contentRange, body, position, buffer, offset, length));
            }

            @Override
            public void close() {
            }

        };
    }

    private interface DownloadHandler<T> {

        T handle(int status, String contentRange, long total, InputStream body) throws IOException;

    }

    private static <T> T download(URI uri, HttpRange range, DownloadHandler<T> handler) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) uri.toURL().openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(60000);
        if (range != null) {
            connection.setRequestProperty(HttpHeaders.RANGE, HttpRange.toString(List.of(range)));
        }
        try {
            int status = connection.getResponseCode();
            if (status == 404) {
                throw new BizException(ErrorCode.BIZ_FILE_NOT_EXIST);
            }
            String contentRange = connection.getHeaderField(HttpHeaders.CONTENT_RANGE);
            if (status == 416 && range != null) {
                return handler.handle(status, contentRange, 0, InputStream.nullInputStream());
            }
            if (status != 200 && !(status == 206 && range != null)) {
                throw new IOException("CloudDrive2 下载失败，HTTP " + status);
            }
            // CloudDrive2 对起点越界的请求也可能返回 206。分段响应的 Content-Length 仅表示本段大小。
            long total = status == 206 ? RequestUtils.resolveTotalSizeFromContentRange(contentRange, -1L)
                    : connection.getContentLengthLong();
            if (range != null && total >= 0 && range.getRangeStart(total) >= total) {
                return handler.handle(416, "bytes */" + total, 0, InputStream.nullInputStream());
            }
            try (InputStream body = connection.getInputStream()) {
                return handler.handle(status, contentRange, total, body);
            }
        } finally {
            connection.disconnect();
        }
    }

}