package im.zhaojun.zfile.module.storage.service.impl;

import cn.hutool.cache.Cache;
import cn.hutool.cache.CacheUtil;
import cn.hutool.crypto.digest.DigestUtil;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.RequestHolder;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.constant.StorageConfigConstant;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.storage.controller.helper.Open115UploadUtils;
import im.zhaojun.zfile.module.storage.controller.proxy.Open115UrlController;
import im.zhaojun.zfile.module.storage.driver.StoragePath;
import im.zhaojun.zfile.module.storage.model.bo.RefreshTokenCacheBO;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.dto.RefreshTokenInfoDTO;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.Open115Param;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.StorageSourceConfigService;
import im.zhaojun.zfile.module.storage.service.base.AbstractOAuthRestClientService;
import im.zhaojun.zfile.module.storage.service.base.BatchMoveSupport;
import im.zhaojun.zfile.module.storage.support.Open115ApiClient;
import im.zhaojun.zfile.module.storage.support.Open115IdCacheService;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.IOUtils;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.*;

@Service
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
@Slf4j
public class Open115ServiceImpl extends AbstractOAuthRestClientService<Open115Param> implements BatchMoveSupport {

    @Resource
    private StorageSourceConfigService storageSourceConfigService;

    /**
     * 默认 User-Agent, 用于获取下载地址时使用.
     */
    private static final String DEFAULT_USER_AGENT = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Safari/537.36";

    private static final String REJECTED_TOKEN_KEY = "rejectedRefreshTokenFingerprint";

    private static final String FC_FILE = "1";

    private final Open115ApiClient api = new Open115ApiClient(this::plainRestClient, this::checkExpiredAndGetAccessToken,
            this::recoverAccessToken);

    private final Open115UploadUtils uploads = new Open115UploadUtils(api);

    private volatile RejectedAuthorization rejectedAuthorization;

    /**
     * 下载地址缓存: 默认过期时间 50 分钟 (115 下载地址到期时间为 1 小时)， key 为 pick_code + userAgent
     */
    private final Cache<String, String> downloadUrls;

    private Open115IdCacheService idCacheService;

    public Open115ServiceImpl() {
        this(50 * 60 * 1000L);
    }

    Open115ServiceImpl(long downloadUrlTtlMillis) {
        downloadUrls = CacheUtil.newLRUCache(1024, downloadUrlTtlMillis);
    }

    private record RejectedAuthorization(String fingerprint, String message) {

    }

    private String remotePath(StoragePath path) {
        return new StoragePath(StringUtils.concat(param.getBasePath(), path.value())).value();
    }

    @Override
    public void init() {
        this.idCacheService = new Open115IdCacheService(this::sendGetRequestWithAuth);
        initTokenCache(storageId, param.getAccessToken(), param.getRefreshToken(), param.getRefreshTokenExpiredAt());
    }

    @Override
    protected Double rateLimitQps() {
        return param.getQps();
    }

    @Override
    public List<FileItemResult> fileList(String folderPath) throws Exception {
        String fullPath = remotePath(toStoragePath(folderPath));
        long observed = idCacheService.revision();
        String pathId = directoryId(fullPath);
        List<FileItemResult> result = new ArrayList<>();
        try {
            idCacheService.forEachChild(pathId, fileItem -> result.add(listJsonToFileItem(fileItem, folderPath, observed)));
        } catch (NotFoundAccessException e) {
            idCacheService.invalidateDirectory(fullPath);
            throw e;
        }
        return result;
    }

    @Override
    public FileItemResult getFileItem(String pathAndName) {
        return getFileItemByStoragePath(toStoragePath(pathAndName).value(),
                FileUtils.getParentPath(pathAndName));
    }

    /**
     * 获取文件原始信息.
     *
     * @param   pathAndName
     *          包含用户根目录、不含 basePath 的路径
     *
     * @return  文件信息，path 为同一口径下的父目录
     */
    public FileItemResult getOriginFileItem(String pathAndName) {
        return getFileItemByStoragePath(pathAndName, FileUtils.getParentPath(pathAndName));
    }

    /**
     * 查询单个文件或文件夹的信息。
     *
     * @param   storagePath
     *          包含用户根目录、不含 basePath 的路径，用于定位文件 ID 和生成下载地址
     *
     * @param   folderPath
     *          返回结果中的 path，由调用方按其入参口径给出父目录
     *
     * @return  文件信息
     */
    private FileItemResult getFileItemByStoragePath(String storagePath, String folderPath) {
        String fullPath = remotePath(new StoragePath(storagePath));
        return itemJsonToFileItem(pathInfo(fullPath), storagePath, folderPath);
    }

    private JsonNode pathInfo(String fullPath) {
        String path = StringUtils.trimEndSlashes(fullPath);
        ObjectNode response = sendPostRequestWithAuth(Open115ApiClient.PATH_INFO_URL, Map.of("path", path.isEmpty() ? "/" : path));
        JsonNode data = response.path("data");
        // 查询尚未上传的路径时，115 会在成功响应中用空数组表示未找到条目。
        if (data.isArray() && data.isEmpty()) {
            throw new NotFoundAccessException(ErrorCode.BIZ_FILE_NOT_EXIST);
        }
        if (!data.isObject()) {
            throw new SystemException("115 路径详情的 data 应为对象，实际类型为 " + data.getNodeType());
        }
        return data;
    }

    private String directoryId(String fullPath) {
        long observed = idCacheService.revision();
        String cached = idCacheService.cachedDirectory(fullPath);
        if (cached != null) {
            return cached;
        }
        String id = lookupId(fullPath, FileTypeEnum.FOLDER);
        idCacheService.rememberLookup(observed, fullPath, id);
        return id;
    }

    private String lookupId(String fullPath, FileTypeEnum type) {
        JsonNode info = pathInfo(fullPath);
        String category = info.path("file_category").asText();
        String id = info.path("file_id").asText("");
        if (!(FC_FILE.equals(category) || "0".equals(category)) || id.isBlank()) {
            throw new SystemException("115 路径详情缺少有效的 file_category 或 file_id");
        }
        if (!(type == FileTypeEnum.FILE ? FC_FILE : "0").equals(category)) {
            throw new NotFoundAccessException(ErrorCode.BIZ_FILE_NOT_EXIST);
        }
        return id;
    }

    @Override
    public boolean newFolder(String path, String name) {
        if (StringUtils.length(name) > 255) {
            throw new BizException(ErrorCode.BIZ_FOLDER_NAME_TOO_LONG);
        }
        String fullPath = remotePath(toStoragePath(path));
        String pathId = directoryId(fullPath);

        // https://www.yuque.com/115yun/open/qur839kyx9cgxpxi
        Map<String, Object> params = new HashMap<>();
        params.put("pid", pathId);
        params.put("file_name", name);
        ObjectNode jsonObject = sendPostRequestWithAuth("https://proapi.115.com/open/folder/add", params);

        JsonNode data = jsonObject.get("data");
        String fileId = data.get("file_id").asText();
        idCacheService.putPathId(StringUtils.concat(fullPath, name), fileId);
        return true;
    }

    @Override
    public boolean deleteFile(String path, String name) {
        return deleteItem(path, name, FileTypeEnum.FILE);
    }

    @Override
    public boolean deleteFolder(String path, String name) {
        return deleteItem(path, name, FileTypeEnum.FOLDER);
    }

    private boolean deleteItem(String path, String name, FileTypeEnum type) {
        String deleteFullPath = remotePath(toStoragePath(path, name));
        String id = lookupId(deleteFullPath, type);
        sendPostRequestWithAuth("https://proapi.115.com/open/ufile/delete", Map.of("file_ids", id));
        if (type == FileTypeEnum.FOLDER) {
            idCacheService.invalidateDirectory(deleteFullPath);
        }
        return true;
    }

    @Override
    public boolean copyFile(String path, String name, String targetPath, String targetName) {
        return copyItem(path, name, targetPath, targetName, FileTypeEnum.FILE);
    }

    @Override
    public boolean copyFolder(String path, String name, String targetPath, String targetName) {
        return copyItem(path, name, targetPath, targetName, FileTypeEnum.FOLDER);
    }

    private boolean copyItem(String path, String name, String targetPath, String targetName, FileTypeEnum type) {
        if (StringUtils.isNotBlank(targetName) && !StringUtils.equals(name, targetName)) {
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION, "115 网盘开放平台不支持在复制时指定新名称");
        }

        String srcFullPath = remotePath(toStoragePath(path, name));
        String targetFullPath = remotePath(toStoragePath(targetPath));

        String srcId = lookupId(srcFullPath, type);
        String targetPathId = directoryId(targetFullPath);

        // https://www.yuque.com/115yun/open/lvas49ar94n47bbk
        Map<String, Object> params = new HashMap<>();
        params.put("pid", targetPathId);
        params.put("file_id", srcId);
        params.put("nodupli", 1);
        sendPostRequestWithAuth("https://proapi.115.com/open/ufile/copy", params);
        return true;
    }

    @Override
    public boolean moveFile(String path, String name, String targetPath, String targetName) {
        return moveItem(path, name, targetPath, targetName, FileTypeEnum.FILE);
    }

    @Override
    public boolean moveFolder(String path, String name, String targetPath, String targetName) {
        return moveItem(path, name, targetPath, targetName, FileTypeEnum.FOLDER);
    }

    @Override
    public Map<String, String> moveBatch(String source, List<String> names, String target, FileTypeEnum type) {
        String sourcePath = remotePath(toStoragePath(source));
        String targetPath = remotePath(toStoragePath(target));
        Set<String> selected = new HashSet<>(names);
        Map<String, String> ids = new LinkedHashMap<>();
        Map<String, String> failures = new HashMap<>();
        String category = type == FileTypeEnum.FILE ? FC_FILE : "0";
        idCacheService.forEachChild(directoryId(sourcePath), item -> {
            String name = item.path("fn").asText();
            if (selected.contains(name) && category.equals(item.path("fc").asText())) {
                String id = item.path("fid").asText("");
                if (id.isBlank() || ids.putIfAbsent(name, id) != null) {
                    failures.put(name, "115 列表中无法确定唯一的条目 ID");
                }
            }
        });
        for (String name : names) {
            if (!ids.containsKey(name)) {
                failures.putIfAbsent(name, ErrorCode.BIZ_FILE_NOT_EXIST.getMessage());
            }
        }
        ids.keySet().removeAll(failures.keySet());
        if (!ids.isEmpty()) {
            String destination = directoryId(targetPath);
            try {
                sendPostRequestWithAuth("https://proapi.115.com/open/ufile/move",
                        Map.of("file_ids", String.join(",", ids.values()), "to_cid", destination));
            } finally {
                if (type == FileTypeEnum.FOLDER) {
                    for (String name : ids.keySet()) {
                        idCacheService.invalidateDirectory(StringUtils.concat(sourcePath, name));
                        idCacheService.invalidateDirectory(StringUtils.concat(targetPath, name));
                    }
                }
            }
        }
        return failures;
    }

    private boolean moveItem(String path, String name, String targetPath, String targetName, FileTypeEnum type) {
        if (StringUtils.length(targetName) > 255) {
            throw new BizException(ErrorCode.BIZ_FOLDER_NAME_TOO_LONG);
        }
        String srcFullPath = remotePath(toStoragePath(path, name));

        String srcId = lookupId(srcFullPath, type);
        String targetPathId = directoryId(remotePath(toStoragePath(targetPath)));

        // https://www.yuque.com/115yun/open/vc6fhi2mrkenmav2
        Map<String, Object> params = new HashMap<>();
        params.put("to_cid", targetPathId);
        params.put("file_ids", srcId);
        sendPostRequestWithAuth("https://proapi.115.com/open/ufile/move", params);

        String movedFullPath = remotePath(toStoragePath(targetPath, name));
        rememberDirectoryMove(type, srcFullPath, movedFullPath, srcId);
        if (renameAfterMove(srcId, name, targetName)) {
            rememberDirectoryMove(type, movedFullPath, remotePath(toStoragePath(targetPath, targetName)), srcId);
        }
        return true;
    }

    /**
     * 115 的移动接口只能换目录，目标名与原名不同时在移动后再改名。
     * 名称为空或与原名相同时不发请求。
     *
     * @return  是否发起了改名请求
     */
    private boolean renameAfterMove(String id, String name, String targetName) {
        if (StringUtils.isBlank(targetName) || StringUtils.equals(name, targetName)) {
            return false;
        }
        Map<String, Object> params = new HashMap<>();
        params.put("file_id", id);
        params.put("file_name", targetName);
        sendPostRequestWithAuth("https://proapi.115.com/open/ufile/update", params);
        return true;
    }

    @Override
    public boolean renameFile(String path, String name, String newName) {
        return renameItem(path, name, newName, FileTypeEnum.FILE);
    }

    @Override
    public boolean renameFolder(String path, String name, String newName) {
        return renameItem(path, name, newName, FileTypeEnum.FOLDER);
    }

    private boolean renameItem(String path, String name, String newName, FileTypeEnum type) {
        if (StringUtils.length(newName) > 255) {
            throw new BizException(ErrorCode.BIZ_FOLDER_NAME_TOO_LONG);
        }
        String fullPath = remotePath(toStoragePath(path, name));
        String id = lookupId(fullPath, type);

        // https://www.yuque.com/115yun/open/gyrpw5a0zc4sengm
        Map<String, Object> params = new HashMap<>();
        params.put("file_id", id);
        params.put("file_name", newName);
        sendPostRequestWithAuth("https://proapi.115.com/open/ufile/update", params);

        rememberDirectoryMove(type, fullPath, remotePath(toStoragePath(path, newName)), id);
        return true;
    }

    private void rememberDirectoryMove(FileTypeEnum type, String source, String target, String id) {
        if (type == FileTypeEnum.FOLDER) {
            idCacheService.invalidateDirectory(source);
            idCacheService.invalidateDirectory(target);
            idCacheService.putPathId(target, id);
        }
    }

    /** 直连地址需要列表中的 pickCode；仅有路径时由下载请求查询。 */
    @Override
    public boolean canBuildPermanentUrlFromPath() {
        return isProxyDownloadEnabled() && isDownloadUrlPermanent();
    }

    @Override
    public String getDownloadUrl(String pathAndName) {
        if (isProxyDownloadEnabled()) {
            return getProxyDownloadUrl(pathAndName);
        } else {
            FileItemResult fileItem = getOriginFileItem(pathAndName);
            if (fileItem == null || fileItem.getType() != FileTypeEnum.FILE) {
                throw new NotFoundAccessException(ErrorCode.BIZ_FILE_NOT_EXIST);
            }
            return fileItem.getUrl();
        }
    }

    private String getProxyDownloadUrlByPickCode(String pathAndName, String pickCode) {
        if (isProxyDownloadEnabled()) {
            return getProxyDownloadUrl(pathAndName);
        } else {
            return StringUtils.concat(getSystemConfigService().getAxiosFromDomainOrSetting(), Open115UrlController.PROXY_DOWNLOAD_LINK_PREFIX, storageId + "", pickCode);
        }
    }

    public String getOpen115DownloadUrlByPickCode(String pickCode) {
        HttpServletRequest request = RequestHolder.getRequest();
        String userAgent;
        if (StringUtils.isBlank(request.getHeader(HttpHeaders.USER_AGENT))) {
            userAgent = DEFAULT_USER_AGENT;
        } else {
            userAgent = request.getHeader(HttpHeaders.USER_AGENT);
        }
        return getOpen115DownloadUrlByPickCode(pickCode, userAgent);
    }

    /**
     * 获取文件下载地址。115 返回的地址与申请时的 User-Agent 绑定，下载时必须使用同一个 User-Agent。
     *
     * @param   pickCode
     *          文件提取码
     * @param   userAgent
     *          申请地址和下载时使用的 User-Agent
     * @return  下载地址
     */
    private String getOpen115DownloadUrlByPickCode(String pickCode, String userAgent) {
        return downloadUrls.get(pickCode + "_" + userAgent, false, () -> {
            Map<String, List<String>> headers = new HashMap<>();
            headers.put(HttpHeaders.USER_AGENT, Collections.singletonList(userAgent));

            // https://www.yuque.com/115yun/open/um8whr91bxb5997o
            ObjectNode jsonObject = api.request("https://proapi.115.com/open/ufile/downurl", HttpMethod.POST,
                    Map.of("pick_code", pickCode),
                    headers
            );

            String finalUrl = null;
            JsonNode dataObject = jsonObject.get("data");
            if (dataObject != null && !dataObject.isEmpty()) {
                Iterator<String> fieldNames = dataObject.propertyNames().iterator();
                if (fieldNames.hasNext()) {
                    String dynamicKey = fieldNames.next();
                    JsonNode fileObject = dataObject.get(dynamicKey);
                    if (fileObject != null) {
                        JsonNode urlObject = fileObject.get("url");
                        if (urlObject != null) {
                            finalUrl = urlObject.get("url").asText();
                        }
                    }
                }
            }

            if (finalUrl == null) {
                throw new BizException(ErrorCode.BIZ_FILE_NOT_EXIST);
            }

            return finalUrl;
        });
    }

    @Override
    public String getUploadUrl(String path, String name, Long size) {
        return super.getProxyUploadUrl(path, name);
    }

    /**
     * 115 上传只能经服务端中转。
     *
     * @return  始终允许服务端代理上传
     */
    @Override
    public boolean isProxyUploadEnabled() {
        return true;
    }

    @Override
    public void uploadFile(String pathAndName, InputStream inputStream, Long size) throws Exception {
        File tempFile = File.createTempFile("open115-upload-", ".tmp");
        try {
            try (FileOutputStream fos = new FileOutputStream(tempFile)) {
                IOUtils.copy(inputStream, fos);
            }

            String fullPath = remotePath(toStoragePath(pathAndName));
            String folderPath = FileUtils.getParentPath(fullPath);
            String fileName = FileUtils.getName(fullPath);
            String pathId = directoryId(folderPath);

            uploads.uploadFile(tempFile, fileName, pathId);
        } finally {
            boolean delete = tempFile.delete();
            if (!delete) {
                log.warn("上传 115 时无法删除临时文件: {}", tempFile.getAbsolutePath());
            }
        }
    }

    @Override
    public ResponseEntity<org.springframework.core.io.Resource> downloadToStream(String pathAndName) throws Exception {
        String fullPath = remotePath(new StoragePath(pathAndName));
        String originUrl = getOpen115DownloadUrlByPickCode(filePickCode(fullPath));
        HttpServletRequest request = RequestHolder.getRequest();
        boolean enableRange = isEffectiveEnableRange(param.isEnableRange(), true);
        executeWithTranslate(() -> {
            streamingRestClient().get()
                    .uri(RestClientSupport.toUri(originUrl))
                    .header(HttpHeaders.ACCEPT_ENCODING, "identity")
                    .headers(headers -> {
                        if (enableRange) {
                            String rangeHeader = request.getHeader(HttpHeaders.RANGE);
                            if (StringUtils.isNotBlank(rangeHeader)) {
                                headers.set(HttpHeaders.RANGE, rangeHeader);
                            }
                        }
                        String userAgent = request.getHeader(HttpHeaders.USER_AGENT);
                        headers.set(HttpHeaders.USER_AGENT, StringUtils.isBlank(userAgent) ? DEFAULT_USER_AGENT : userAgent);
                    })
                    .exchange((_, clientResponse) -> {
                        writeDownloadResponse(clientResponse, enableRange);
                        return null;
                    });
            return null;
        });

        return null;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void consumeDownloadStream(String pathAndName, DownloadStreamConsumer consumer) {
        String fullPath = remotePath(new StoragePath(pathAndName));
        String originUrl = getInternalDownloadUrl(fullPath);

        executeWithTranslate(() -> {
            streamingRestClient().get()
                    .uri(RestClientSupport.toUri(originUrl))
                    .headers(headers -> headers.set(HttpHeaders.USER_AGENT, DEFAULT_USER_AGENT))
                    .exchange((_, clientResponse) -> {
                        consumeClientHttpResponseBody(clientResponse, consumer);
                        return null;
                    });
            return null;
        });
    }

    /**
     * {@inheritDoc}
     *
     * <p>下载地址与 User-Agent 绑定，只在打开时按默认 User-Agent 获取一次，各次区间读取使用同一 User-Agent。</p>
     */
    @Override
    public RangeReader openRangeReader(String pathAndName) {
        URI downloadUri = RestClientSupport.toUri(getInternalDownloadUrl(
                remotePath(new StoragePath(pathAndName))));
        return new RangeReader() {

            @Override
            public int read(long position, byte[] buffer, int offset, int length) throws IOException {
                return readRange(streamingRestClient().get()
                        .uri(downloadUri)
                        .header(HttpHeaders.USER_AGENT, DEFAULT_USER_AGENT), position, buffer, offset, length);
            }

            @Override
            public void close() {
            }

        };
    }

    /**
     * 获取服务端内部读取用的下载地址，按默认 User-Agent 申请。
     */
    private String getInternalDownloadUrl(String fullPath) {
        return getOpen115DownloadUrlByPickCode(filePickCode(fullPath), DEFAULT_USER_AGENT);
    }

    private String filePickCode(String fullPath) {
        JsonNode info = pathInfo(fullPath);
        if ("0".equals(info.path("file_category").asText())) {
            throw new NotFoundAccessException(ErrorCode.BIZ_FILE_NOT_EXIST);
        }
        String code = info.path("pick_code").asText("");
        if (code.isBlank()) {
            throw new SystemException("115 文件详情缺少 pick_code");
        }
        return code;
    }

    /**
     * 按 115 刷新响应的 expires_in 保存新令牌到期时间。
     */
    @Override
    public void refreshAccessToken() {
        refreshOAuth2Token(storageId, storageSourceConfigService, null, this::requestToken);
    }

    @Override
    public StorageSourceMetadata getStorageSourceMetadata() {
        StorageSourceMetadata storageSourceMetadata = new StorageSourceMetadata();
        storageSourceMetadata.setUploadType(StorageSourceMetadata.UploadType.PROXY);
        return storageSourceMetadata;
    }

    @Override
    public StorageTypeEnum getStorageTypeEnum() {
        return StorageTypeEnum.OPEN115;
    }

    /**
     * 用刷新令牌请求 115 令牌接口，见 <a href="https://www.yuque.com/115yun/open/opnx8yezo4at2be6">刷新 access_token</a>。
     *
     * @param   refreshToken
     *          当前刷新令牌
     *
     * @return  响应 data 中的令牌信息；请求失败或接口返回失败状态时抛出异常
     */
    private JsonNode requestToken(String refreshToken) {
        if (StringUtils.isBlank(refreshToken)) {
            throw new SystemException("115 缺少刷新令牌，请重新授权");
        }
        String fingerprint = DigestUtil.sha256Hex(refreshToken);
        RejectedAuthorization previous = rejectedAuthorization;
        if (previous != null && fingerprint.equals(previous.fingerprint())) {
            throw new SystemException(previous.message());
        }
        if (fingerprint.equals(param.getRejectedRefreshTokenFingerprint())) {
            throw new SystemException("115 刷新令牌已失效，需要重新授权");
        }
        try {
            JsonNode data = api.refresh("https://passportapi.115.com/open/refreshToken", refreshToken).path("data");
            if (data.path("refresh_token").asText("").isBlank()) {
                throw new SystemException("115 刷新响应缺少轮换后的 refresh_token");
            }
            return data;
        } catch (Open115ApiClient.ApiFailure e) {
            if (e.requiresAuthorization()) {
                String message = "115 需要重新授权：" + e.getMessage();
                rejectedAuthorization = new RejectedAuthorization(fingerprint, message);
                try {
                    storageSourceConfigService.saveValue(storageId, StorageTypeEnum.OPEN115, REJECTED_TOKEN_KEY,
                            "已失效刷新令牌指纹", fingerprint);
                } catch (RuntimeException persistenceFailure) {
                    e.addSuppressed(persistenceFailure);
                    log.warn("保存 115 重新授权状态失败，存储源 ID: {}", storageId, persistenceFailure);
                }
                throw new SystemException(message, e);
            }
            throw e;
        }
    }

    private String recoverAccessToken(String rejected) {
        if (storageId <= 0 || StorageContextFlag.CONNECTION_PROBE.isActive()) {
            throw new SystemException("115 测试连接的访问令牌失效，请重新授权");
        }
        synchronized (("storage-refresh-" + storageId).intern()) {
            RefreshTokenCacheBO.RefreshTokenInfo cached = RefreshTokenCacheBO.getRefreshTokenInfo(storageId);
            if (cached != null && !cached.isExpired() && !rejected.equals(cached.getData().getAccessToken())) {
                return cached.getData().getAccessToken();
            }
            Map<String, String> saved = new HashMap<>();
            for (StorageSourceConfig config : storageSourceConfigService.reloadStorageConfig(storageId)) {
                saved.put(config.getName(), config.getValue());
            }
            String access = saved.get(StorageConfigConstant.ACCESS_TOKEN_KEY);
            String refresh = saved.get(StorageConfigConstant.REFRESH_TOKEN_KEY);
            String expiry = saved.get(StorageConfigConstant.REFRESH_TOKEN_EXPIRED_AT_KEY);
            if (StringUtils.isNotBlank(access) && !access.equals(rejected) && StringUtils.isNotBlank(expiry)
                    && StringUtils.isNotBlank(refresh)) {
                var info = RefreshTokenCacheBO.RefreshTokenInfo.success(
                        RefreshTokenInfoDTO.success(access, refresh, Integer.valueOf(expiry)));
                if (!info.isExpired()) {
                    RefreshTokenCacheBO.putRefreshTokenInfo(storageId, info);
                    return access;
                }
            }
            refreshAccessToken();
            return RefreshTokenCacheBO.getRefreshTokenInfo(storageId).getData().getAccessToken();
        }
    }

    private ObjectNode sendPostRequestWithAuth(String url, Map<String, Object> form) {
        return api.request(url, HttpMethod.POST, form, null);
    }

    private ObjectNode sendGetRequestWithAuth(String url, Map<String, Object> form) {
        return api.request(url, HttpMethod.GET, form, null);
    }

    /**
     * 将 115 接口返回的 JSON 对象转为 FileItemResult 对象
     *
     * @param jsonObject    JSON 对象
     * @return              FileItemResult 对象
     */
    private FileItemResult listJsonToFileItem(JsonNode jsonObject, String folderPath, long observed) {
        FileItemResult fileItemResult = new FileItemResult();
        fileItemResult.setName(jsonObject.get("fn").asText());
        fileItemResult.setSize(jsonObject.has("fs") ? jsonObject.get("fs").asLong() : null);
        fileItemResult.setTime(new Date(jsonObject.get("upt").asLong() * 1000));

        if (Objects.equals(jsonObject.get("fc").asText(), FC_FILE)) {
            fileItemResult.setType(FileTypeEnum.FILE);

            if (shouldGenerateFileDownloadUrl()) {
                String pickCode = jsonObject.get("pc").asText();
                fileItemResult.setUrl(getProxyDownloadUrlByPickCode(
                        toStoragePath(folderPath, fileItemResult.getName()).value(), pickCode));
            }
            fileItemResult.setThumbnailUrl(getListThumbnailUrl(jsonObject));
        } else {
            fileItemResult.setType(FileTypeEnum.FOLDER);
            String fullPath = remotePath(toStoragePath(folderPath, fileItemResult.getName()));
            idCacheService.rememberLookup(observed, fullPath, jsonObject.get("fid").asText());
        }
        fileItemResult.setPath(folderPath);
        return fileItemResult;
    }

    /**
     * 将 115 详情接口返回的 JSON 对象转为 FileItemResult 对象
     *
     * @param   jsonObject
     *          详情接口返回的 data 对象
     *
     * @param   storagePath
     *          包含用户根目录、不含 basePath 的文件路径
     *
     * @param   folderPath
     *          返回结果中的 path
     *
     * @return  FileItemResult 对象
     */
    private FileItemResult itemJsonToFileItem(JsonNode jsonObject, String storagePath, String folderPath) {
        FileItemResult fileItemResult = new FileItemResult();
        fileItemResult.setName(jsonObject.get("file_name").asText());
        JsonNode sizeBytes = jsonObject.get("size_byte");
        if (sizeBytes == null || !sizeBytes.isIntegralNumber() || !sizeBytes.canConvertToLong() || sizeBytes.longValue() < 0) {
            throw new SystemException("115 文件详情的 size_byte 必须为非负长整数，file_id: " + jsonObject.path("file_id").asText());
        }
        fileItemResult.setSize(sizeBytes.longValue());
        fileItemResult.setTime(new Date(jsonObject.get("utime").asLong() * 1000));

        if (Objects.equals(jsonObject.get("file_category").asText(), FC_FILE)) {
            fileItemResult.setType(FileTypeEnum.FILE);

            if (shouldGenerateFileDownloadUrl()) {
                String pickCode = jsonObject.get("pick_code").asText();
                fileItemResult.setUrl(getProxyDownloadUrlByPickCode(storagePath, pickCode));
            }
        } else {
            fileItemResult.setType(FileTypeEnum.FOLDER);
        }
        fileItemResult.setPath(folderPath);
        return fileItemResult;
    }

    /**
     * 优先使用 thumb 图片缩略图，缺省时使用 v_img 视频分辨率图标。是否展示由缩略图服务按开关和下载权限决定。
     *
     * @param   jsonObject
     *          列表接口返回的文件项
     * @return  缩略图地址；两个字段都为空时返回 null
     */
    private static String getListThumbnailUrl(JsonNode jsonObject) {
        String thumbnailUrl = jsonObject.path("thumb").asText("");
        if (thumbnailUrl.isBlank()) {
            thumbnailUrl = jsonObject.path("v_img").asText("");
        }
        return thumbnailUrl.isBlank() ? null : thumbnailUrl;
    }

    @Override
    public void destroy() {
        downloadUrls.clear();
        if (idCacheService != null) {
            idCacheService.clear();
        }
    }

}