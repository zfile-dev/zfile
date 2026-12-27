package im.zhaojun.zfile.module.storage.service.impl;

import im.zhaojun.zfile.module.storage.driver.StoragePath;
import cn.hutool.core.convert.Convert;
import cn.hutool.core.exceptions.ExceptionUtil;
import cn.hutool.crypto.SecureUtil;
import com.UpYun;
import com.upyun.RestManager;
import com.upyun.UpAPIException;
import com.upyun.UpException;
import com.upyun.UpYunUtils;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.Lazy;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.RequestHolder;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.storage.constant.StorageSourceConnectionProperties;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.UpYunParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import im.zhaojun.zfile.module.storage.util.ProxyDownloadUrlUtils;
import lombok.extern.slf4j.Slf4j;
import okhttp3.HttpUrl;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.util.*;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

/**
 * @author zhaojun
 */
@Service
@Slf4j
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class UpYunServiceImpl extends AbstractProxyTransferService<UpYunParam> {

    private static final int DOWNLOAD_ERROR_RESPONSE_PREVIEW_CHARS = 4096;

    private static final String DELETE_NO_EMPTY_FOLDERS_MESSAGE = "directory not empty";

    private static final String END_MARK = "g2gCZAAEbmV4dGQAA2VvZg";

    private UpYun upYun;

    private RestManager restManager;

    /**
     * 区间读取使用的 HTTP 客户端。SDK 的读取文件接口不能附加 Range 请求头，因此按 SDK 相同的签名方式自行发送请求。
     */
    private final Lazy<RestClientHandle> rangeRestClientHandle = new Lazy<>(RestClientSupport::createHandle);

    private static volatile boolean isFirstUpload = true;

    private static final Lock lock = new ReentrantLock();

    /**
     * 默认 Token 过期时间，单位：秒，默认 24 小时
     */
    private static final long DEFAULT_TOKEN_EXPIRE_SECONDS = 24 * 60 * 60L;

    private static final String DEFAULT_UPLOAD_ENDPOINT = "https://v0.api.upyun.com";

    private String remotePath(StoragePath path) {
        return StringUtils.concat(param.getBasePath(), path.value());
    }

    @Override
    public void init() {
        restManager = new RestManager(param.getBucketName(), param.getUsername(), param.getPassword());
        restManager.setTimeout(StorageSourceConnectionProperties.DEFAULT_CONNECTION_TIMEOUT_SECONDS);
        upYun = new UpYun(param.getBucketName(), param.getUsername(), param.getPassword());
        upYun.setTimeout(StorageSourceConnectionProperties.DEFAULT_CONNECTION_TIMEOUT_SECONDS);
    }

    @Override
    public List<FileItemResult> fileList(String folderPath) throws Exception {
        ArrayList<FileItemResult> fileItemList = new ArrayList<>();
        String nextMark = null;

        do {
            HashMap<String, String> hashMap = new HashMap<>(24);
            hashMap.put("x-list-iter", nextMark);
            hashMap.put("x-list-limit", "100");
            UpYun.FolderItemIter folderItemIter;
            try {
                folderItemIter = upYun.readDirIter(
                        StringUtils.encodeAllIgnoreSlashes(remotePath(toStoragePath(folderPath))), hashMap);
            } catch (UpAPIException e) {
                if (e.statusCode == 404) {
                    throw new BizException(ErrorCode.BIZ_FOLDER_NOT_EXIST);
                }
                throw e;
            }
            nextMark = folderItemIter.iter;
            if (nextMark == null) {
                throw new SystemException("又拍云目录列表响应缺少分页标记 iter, 无法判断是否已读完: " + folderPath);
            }
            ArrayList<UpYun.FolderItem> folderItems = folderItemIter.files;
            if (folderItems != null) {
                for (UpYun.FolderItem folderItem : folderItems) {
                    FileItemResult fileItemResult = new FileItemResult();
                    fileItemResult.setName(folderItem.name);
                    fileItemResult.setSize(folderItem.size);
                    fileItemResult.setTime(folderItem.date);
                    fileItemResult.setPath(folderPath);
                    fileItemResult.setType("folder".equals(folderItem.type) ? FileTypeEnum.FOLDER : FileTypeEnum.FILE);
                    fillFileItemDownloadUrl(fileItemResult, folderPath);
                    fileItemList.add(fileItemResult);
                }
            }
        } while (!END_MARK.equals(nextMark));
        return fileItemList;
    }

    /**
     * 配置了防盗链 Token 时直链带有限时签名。
     */
    @Override
    protected boolean isDirectDownloadUrlPermanent() {
        return StringUtils.isEmpty(param.getToken());
    }

    @Override
    public String getDownloadUrl(String pathAndName) {
        if (isProxyDownloadEnabled()) {
            return super.getProxyDownloadUrl(pathAndName);
        } else {
            return getOriginDownloadUrl(pathAndName);
        }
    }

    public String getOriginDownloadUrl(String pathAndName) {
        String fullPath = remotePath(new StoragePath(pathAndName));

        String domain = StringUtils.isBlank(param.getDomain()) ? "http://" + param.getBucketName() + ".test.upcdn.net" : param.getDomain();

        String baseDownloadUrl = StringUtils.concat(domain, StringUtils.encodeAllIgnoreSlashes(fullPath));
        if (StringUtils.isNotEmpty(param.getToken())) {
            // 签名中的路径缺少开头的 / 时防盗链无效；fullPath 由 StringUtils.concat 生成，总以 / 开头.
            long ttlSeconds = ProxyDownloadUrlUtils.resolveSignatureSeconds(param.getProxyTokenTime());
            long etime = System.currentTimeMillis() / 1000 + ttlSeconds;
            String downloadToken = SecureUtil.md5(param.getToken() + "&" + etime + "&" + fullPath).substring(12, 20);
            baseDownloadUrl += "?_upt=" + downloadToken + etime;
        }

        return baseDownloadUrl;
    }

    @Override
    public StorageTypeEnum getStorageTypeEnum() {
        return StorageTypeEnum.UPYUN;
    }

    @Override
    public FileItemResult getFileItem(String pathAndName) {
        String encodeFullUrl = StringUtils.encodeAllIgnoreSlashes(remotePath(toStoragePath(pathAndName)));
        Map<String, String> fileInfo;
        try {
            fileInfo = upYun.getFileInfo(encodeFullUrl);
        } catch (IOException | UpException e) {
            throw ExceptionUtil.wrapRuntime(e);
        }

        if (fileInfo == null) {
            return null;
        }

        String name = FileUtils.getName(pathAndName);
        String folderPath = FileUtils.getParentPath(pathAndName);
        FileItemResult fileItemResult = new FileItemResult();
        fileItemResult.setName(name);
        fileItemResult.setSize(Long.valueOf(fileInfo.get("x-upyun-file-size")));
        fileItemResult.setTime(new Date(Long.parseLong(fileInfo.get("x-upyun-file-date")) * 1000));
        fileItemResult.setPath(folderPath);

        if ("folder".equals(fileInfo.get("x-upyun-file-type"))) {
            fileItemResult.setType(FileTypeEnum.FOLDER);
        } else {
            fileItemResult.setType(FileTypeEnum.FILE);
            fileItemResult.setUrl(getDownloadUrl(toStoragePath(pathAndName).value()));
        }
        return fileItemResult;
    }

    @Override
    public boolean newFolder(String path, String name) {
        String fullPath = StringUtils.encodeAllIgnoreSlashes(remotePath(toStoragePath(path, name)));
        try {
            return upYun.mkDir(fullPath, true);
        } catch (IOException | UpException e) {
            throw ExceptionUtil.wrapRuntime(e);
        }
    }

    @Override
    public boolean deleteFile(String path, String name) {
        String fullPath = StringUtils.encodeAllIgnoreSlashes(remotePath(toStoragePath(path, name)));
        try {
            return upYun.deleteFile(fullPath, null);
        } catch (IOException | UpException e) {
            if (e instanceof  UpException) {
                String message = e.getMessage();
                if (StringUtils.contains(message, DELETE_NO_EMPTY_FOLDERS_MESSAGE)) {
                    throw new BizException(ErrorCode.BIZ_DELETE_FILE_NOT_EMPTY);
                }
            }
            throw ExceptionUtil.wrapRuntime(e);
        }
    }

    @Override
    public boolean deleteFolder(String path, String name) {
        return deleteFile(path, name);
    }

    @Override
    public boolean renameFile(String path, String name, String newName) {
        String srcPath = StringUtils.concat(true, param.getBucketName(), remotePath(toStoragePath(path, name)));
        String distPath = StringUtils.encodeAllIgnoreSlashes(remotePath(toStoragePath(path, newName)));

        try {
            return upYun.moveFile(distPath, srcPath);
        } catch (IOException | UpException e) {
            throw ExceptionUtil.wrapRuntime(e);
        }
    }

    @Override
    public boolean renameFolder(String path, String name, String newName) {
        throw new BizException(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION);
    }

    @Override
    public String getUploadUrl(String path, String name, Long size) {
        if (param.isEnableProxyUpload()) {
            return super.getProxyUploadUrl(path, name);
        }

        String pathPrefix = remotePath(toStoragePath(path));
        String fullUri = StringUtils.concat(StringUtils.SLASH, param.getBucketName(), pathPrefix, name);
        String encodedFullUri = StringUtils.encodeAllIgnoreSlashes(fullUri);

        long expireAt = System.currentTimeMillis() / 1000 + DEFAULT_TOKEN_EXPIRE_SECONDS;
        String token = generateToken(SecureUtil.md5(param.getPassword()), "PUT", encodedFullUri, expireAt);

        Map<String, Object> uploadConfig = new HashMap<>(8);
        uploadConfig.put("endpoint", DEFAULT_UPLOAD_ENDPOINT);
        uploadConfig.put("bucket", param.getBucketName());
        uploadConfig.put("operator", param.getUsername());
        uploadConfig.put("token", token);
        uploadConfig.put("uriPrefix", encodedFullUri);
        uploadConfig.put("expireAt", expireAt);
        uploadConfig.put("pathPrefix", pathPrefix);

        return JsonUtil.toJson(uploadConfig);
    }

    @Override
    public boolean copyFile(String path, String name, String targetPath, String targetName) {
        String srcPath = StringUtils.concat(true, param.getBucketName(), remotePath(toStoragePath(path, name)));
        String distPath = StringUtils.encodeAllIgnoreSlashes(remotePath(toStoragePath(targetPath, targetName)));

        try {
            return upYun.copyFile(distPath, srcPath);
        } catch (IOException | UpException e) {
            throw ExceptionUtil.wrapRuntime(e);
        }
    }

    @Override
    public boolean copyFolder(String path, String name, String targetPath, String targetName) {
        throw new BizException(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION);
    }

    @Override
    public boolean moveFile(String path, String name, String targetPath, String targetName) {
        String srcPath = StringUtils.concat(true, param.getBucketName(), remotePath(toStoragePath(path, name)));
        String distPath = StringUtils.encodeAllIgnoreSlashes(remotePath(toStoragePath(targetPath, targetName)));

        try {
            return upYun.moveFile(distPath, srcPath);
        } catch (IOException | UpException e) {
            throw ExceptionUtil.wrapRuntime(e);
        }
    }

    @Override
    public boolean moveFolder(String path, String name, String targetPath, String targetName) {
        throw new BizException(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION);
    }

    /**
     * 根据又拍云 Token 认证规则生成上传凭证，不暴露密码摘要。
     *
     * @param   passwordMd5
     *          操作员密码的 MD5 值
     * @param   method
     *          HTTP 方法
     * @param   uriPrefix
     *          授权的 URI 前缀
     * @param   expireAt
     *          过期时间（秒级时间戳）
     *
     * @return  上传 Token
     */
    private String generateToken(String passwordMd5, String method, String uriPrefix, long expireAt) {
        List<String> parts = new ArrayList<>();
        if (StringUtils.isNotEmpty(method)) {
            parts.add(method);
        }
        if (StringUtils.isNotEmpty(uriPrefix)) {
            parts.add(uriPrefix);
        }
        parts.add(String.valueOf(expireAt));
        String signSource = String.join("&", parts);
        byte[] hmac = SecureUtil.hmacSha1(passwordMd5).digest(signSource);
        return Base64.getEncoder().encodeToString(hmac);
    }

    /**
     * 进程内首次上传成功前，所有又拍云存储源的上传共用同一把静态锁串行执行，首次成功后不再加锁；
     * 用于规避多个上传同时作为首次上传调用又拍云上传接口时出现的异常。
     */
    @Override
    public void uploadFile(String pathAndName, InputStream inputStream, Long size) throws IOException, UpException {
        if (isFirstUpload) {
            // 持锁后无论标志是否已被前一个线程置位，本次文件都要上传
            lock.lock();
            try {
                tryUpload(pathAndName, inputStream);
                isFirstUpload = false;
            } finally {
                lock.unlock();
            }
        } else {
            tryUpload(pathAndName, inputStream);
        }
    }

    private void tryUpload(String pathAndName, InputStream inputStream) throws IOException, UpException {
        String encodeFullUrl = StringUtils.encodeAllIgnoreSlashes(remotePath(toStoragePath(pathAndName)));
        boolean isSuccess = upYun.writeFile(encodeFullUrl, inputStream, true, null);
        if (!isSuccess) {
            log.error("又拍云上传失败，pathAndName：{}", pathAndName);
            throw new UpException("上传失败");
        }
    }

    @Override
    public ResponseEntity<Resource> downloadToStream(String pathAndName) throws Exception {
        String fullUrl = remotePath(new StoragePath(pathAndName));
        DownloadRequest download = downloadRequest(isEffectiveEnableRange(param.isEnableRange(), true));
        if (download.range() != null) {
            downloadHttpFile(signedGet(fileUrl(fullUrl)), FileUtils.getName(pathAndName), download, null);
            return null;
        }
        Response response = restManager.readFile(fullUrl);
        ResponseBody responseBody = response.body();
        if (responseBody == null) {
            throw new SystemException("UpYun 响应体为空");
        }
        InputStream inputStream = responseBody.byteStream();
        String fileName = FileUtils.getName(pathAndName);
        Long fileSize = download.rangeEnabled()
                ? Convert.toLong(response.header(HttpHeaders.CONTENT_LENGTH, "0"))
                : null;
        RequestHolder.writeFile(inputStream, fileName, fileSize, getEffectiveProxyLimitSpeed(), false, param.isProxyLinkForceDownload());
        return null;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void consumeDownloadStream(String pathAndName, DownloadStreamConsumer consumer) throws Exception {
        String fullUrl = remotePath(new StoragePath(pathAndName));
        try (Response response = restManager.readFile(fullUrl)) {
            ResponseBody responseBody = response.body();
            if (!response.isSuccessful() || response.code() == 206) {
                String responseText = null;
                if (responseBody != null) {
                    try (Reader reader = responseBody.charStream()) {
                        char[] preview = new char[DOWNLOAD_ERROR_RESPONSE_PREVIEW_CHARS];
                        int totalRead = 0;
                        int currentRead;
                        while (totalRead < preview.length
                                && (currentRead = reader.read(preview, totalRead, preview.length - totalRead)) != -1) {
                            totalRead += currentRead;
                        }
                        responseText = new String(preview, 0, totalRead);
                    }
                }
                throw new SystemException("UpYun 下载失败, HTTP 状态码: " + response.code()
                        + ", 响应摘要: " + LogSanitizer.summarize(responseText));
            }
            if (responseBody == null) {
                throw new SystemException("UpYun 响应体为空");
            }
            try (InputStream inputStream = responseBody.byteStream()) {
                consumer.accept(inputStream);
            }
        }
    }

    private HttpUrl fileUrl(String fullPath) {
        return HttpUrl.get(restManager.getApiDomain()).newBuilder()
                .addPathSegment(param.getBucketName())
                .addPathSegments(StringUtils.trimStartSlashes(fullPath))
                .build();
    }

    private RestClient.RequestHeadersSpec<?> signedGet(HttpUrl url) throws IOException {
        String date = UpYunUtils.getGMTDate();
        try {
            String authorization = UpYunUtils.sign("GET", date, url.encodedPath(), param.getUsername(),
                    UpYunUtils.md5(param.getPassword()), null);
            return rangeRestClientHandle.get().getStreamingRestClient().get()
                    .uri(url.uri())
                    .header(HttpHeaders.DATE, date)
                    .header(HttpHeaders.AUTHORIZATION, authorization);
        } catch (UpException e) {
            throw new IOException("又拍云请求签名失败", e);
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>请求 REST API 的文件地址，每次读取按 SDK 的签名规则重新签名，避免签名中的日期过期。</p>
     */
    @Override
    public RangeReader openRangeReader(String pathAndName) {
        HttpUrl url = fileUrl(remotePath(new StoragePath(pathAndName)));
        return new RangeReader() {

            @Override
            public int read(long position, byte[] buffer, int offset, int length) throws IOException {
                return readRange(signedGet(url), position, buffer, offset, length);
            }

            @Override
            public void close() {
            }

        };
    }

    @Override
    public StorageSourceMetadata getStorageSourceMetadata() {
        StorageSourceMetadata storageSourceMetadata = new StorageSourceMetadata();
        if (param.isEnableProxyUpload()) {
            storageSourceMetadata.setUploadType(StorageSourceMetadata.UploadType.PROXY);
        } else {
            storageSourceMetadata.setUploadType(StorageSourceMetadata.UploadType.UPYUN);
        }
        storageSourceMetadata.setSupportRenameFolder(false);
        storageSourceMetadata.setSupportMoveFolder(false);
        storageSourceMetadata.setSupportCopyFolder(false);
        storageSourceMetadata.setSupportDeleteNotEmptyFolder(false);
        storageSourceMetadata.setNeedCreateFolderBeforeUpload(true);
        return storageSourceMetadata;
    }

}