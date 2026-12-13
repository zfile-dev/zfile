package im.zhaojun.zfile.module.storage.service.base;

import im.zhaojun.zfile.module.storage.driver.StoragePath;
import cn.hutool.core.convert.Convert;
import cn.hutool.jwt.JWT;
import cn.hutool.jwt.JWTPayload;
import cn.hutool.jwt.JWTUtil;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.config.ZFileProperties;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.core.exception.system.UploadFileFailSystemException;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.RequestHolder;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.MicrosoftCloudEnum;
import im.zhaojun.zfile.module.storage.model.param.MicrosoftDriveParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.StorageSourceConfigService;
import im.zhaojun.zfile.module.storage.service.upload.UploadConflictStrategyContext;
import jakarta.annotation.Nullable;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.*;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.util.StreamUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * @author zhaojun
 */
@Slf4j
public abstract class AbstractMicrosoftDriveService<P extends MicrosoftDriveParam> extends AbstractOAuthRestClientService<P> {

    @Resource
    private StorageSourceConfigService storageSourceConfigService;

    @Resource
    private ZFileProperties zFileProperties;

    protected static final String DRIVER_ROOT_URL = "https://{graphEndPoint}/v1.0/{type}/drive/root/children?select=name,size,lastModifiedDateTime,file,@microsoft.graph.downloadUrl,@odata.nextLink,value";

    protected static final String DRIVER_ITEMS_URL = "https://{graphEndPoint}/v1.0/{type}/drive/root:{path}:/children?select=name,size,lastModifiedDateTime,file,@microsoft.graph.downloadUrl,@odata.nextLink,value";

    protected static final String DRIVER_ROOT_FOLDER_URL = "https://{graphEndPoint}/v1.0/{type}/drive/root?select=name,size,lastModifiedDateTime,file,id";

    protected static final String DRIVER_ITEM_URL = "https://{graphEndPoint}/v1.0/{type}/drive/root:{path}?select=name,size,lastModifiedDateTime,file,@microsoft.graph.downloadUrl,id";

    protected static final String DRIVER_ITEM_OPERATOR_URL = "https://{graphEndPoint}/v1.0/{type}/drive/root:{path}";

    protected static final String CREATE_UPLOAD_SESSION_URL = "https://{graphEndPoint}/v1.0/{type}/drive/root:{path}:/createUploadSession";

    /**
     * 简单上传 API, 仅用于 0 字节空文件 (createUploadSession 分片会话不支持 0 字节)
     */
    protected static final String PUT_CONTENT_URL = "https://{graphEndPoint}/v1.0/{type}/drive/root:{path}:/content";

    private static final String DRIVER_COPY_URL = "https://{graphEndPoint}/v1.0/{type}/drive/root:{path}:/copy";

    private static final String ONE_DRIVE_FILE_FLAG = "file";

    private static final int MAX_OPERATION_ERROR_BODY_BYTES = 2048;

    private String remotePath(StoragePath path) {
        return StringUtils.concat(param.getBasePath(), path.value());
    }

    @Override
    public void init() {
        Integer refreshTokenExpiredAt = param.getRefreshTokenExpiredAt();
        if (refreshTokenExpiredAt == null) {
            refreshTokenExpiredAt = parseAccessTokenExpiredAt();
        }
        initTokenCache(storageId, param.getAccessToken(), param.getRefreshToken(), refreshTokenExpiredAt);
    }

    /**
     * 存储源未保存令牌到期时间时，从 JWT 格式 AccessToken 的 exp 声明读取。
     *
     * @return  到期时间戳（秒）；AccessToken 不是 JWT 或缺少 exp 时返回 null，初始化随即刷新令牌
     */
    private Integer parseAccessTokenExpiredAt() {
        try {
            JWT jwt = JWTUtil.parseToken(param.getAccessToken());
            JWTPayload payload = jwt.getPayload();
            Integer expiredAt = Convert.toInt(payload.getClaim("exp"));
            if (log.isDebugEnabled()) {
                log.debug("初始化时尝试根据 AccessToken 自动解析到期时间: {}", expiredAt);
            }
            return expiredAt;
        } catch (Exception e) {
            log.warn("初始化时尝试根据 AccessToken 自动解析到期时间异常", e);
            return null;
        }
    }

    @Override
    public List<FileItemResult> fileList(String folderPath) {
        String fullPath = StringUtils.trimEndSlashes(remotePath(toStoragePath(folderPath)));

        List<FileItemResult> result = new ArrayList<>();
        String nextPageLink = null;

        do {
            String requestUrl;

            if (nextPageLink != null) {
                requestUrl = nextPageLink;
            } else if (StringUtils.SLASH.equalsIgnoreCase(fullPath) || "".equalsIgnoreCase(fullPath)) {
                requestUrl = DRIVER_ROOT_URL;
            } else {
                requestUrl = DRIVER_ITEMS_URL;
            }

            HttpHeaders authHeaders = getAuthorizationHeaders();
            RestClient.RequestHeadersSpec<?> requestSpec;
            if (nextPageLink != null) {
                // nextLink 已是编码完整的 URL，以 URI 原样发送，避免 %2B、%26 被还原或被当作 URI 模板重新展开
                requestSpec = restClient().get()
                        .uri(URI.create(requestUrl))
                        .headers(headers -> headers.addAll(authHeaders));
            } else {
                requestSpec = restClient().get()
                        .uri(requestUrl, getCloud().getGraphEndPoint(), getType(), fullPath)
                        .headers(headers -> headers.addAll(authHeaders));
            }

            String body;
            try {
                body = requestSpec.retrieve().body(String.class);
            } catch (RestClientResponseException e) {
                if (e.getStatusCode().value() == HttpStatus.NOT_FOUND.value()) {
                    throw new BizException(ErrorCode.BIZ_FOLDER_NOT_EXIST);
                }
                throw e;
            }
            if (body == null || body.isEmpty()) {
                return Collections.emptyList();
            }

            ObjectNode root = JsonUtil.parseObjectNode(body);
            // body 在前面已判空, root 非 null; value 字段可能缺失, 缺失时该页无文件
            ArrayNode fileList = (ArrayNode) root.get("value");
            if (fileList != null) {
                for (int i = 0; i < fileList.size(); i++) {
                    result.add(jsonToUserFileItem(fileList.get(i), folderPath));
                }
            }

            nextPageLink = root.has("@odata.nextLink") ? root.get("@odata.nextLink").asText() : null;
        } while (nextPageLink != null);

        return result;
    }

    @Override
    public FileItemResult getFileItem(String pathAndName) {
        JsonNode fileItem = getFileOriginInfo(toStoragePath(pathAndName).value());
        if (fileItem == null) return null;

        return jsonToUserFileItem(fileItem, FileUtils.getParentPath(pathAndName));
    }


    /**
     * 获取原始的 FileItem 信息，url 为 Graph 返回的下载地址，不按代理下载开关改写。供下载相关方法读取远端文件。
     *
     * @param   pathAndName
     *          包含用户根目录、不含 basePath 的路径
     *
     * @return  文件信息，path 为同一口径下的父目录；文件不存在时返回 null
     */
    public FileItemResult getOriginFileItem(String pathAndName) {
        JsonNode fileItem = getFileOriginInfo(pathAndName);
        if (fileItem == null) return null;

        String folderPath = FileUtils.getParentPath(pathAndName);
        return jsonToFileItem(fileItem, folderPath);
    }

    @Nullable
    private JsonNode getFileOriginInfo(String pathAndName) {
        String fullPath = remotePath(new StoragePath(pathAndName));
        String uri = DRIVER_ITEM_URL;
        if (StringUtils.SLASH.equalsIgnoreCase(fullPath) || "".equalsIgnoreCase(fullPath)) {
            uri = DRIVER_ROOT_FOLDER_URL;
        }

        HttpHeaders authHeaders = getAuthorizationHeaders();
        String body;
        try {
            body = restClient().get()
                    .uri(uri, getCloud().getGraphEndPoint(), getType(), fullPath)
                    .headers(headers -> headers.addAll(authHeaders))
                    .retrieve()
                    .body(String.class);
        } catch (RestClientResponseException e) {
            // 资源不存在(itemNotFound): Graph 对不存在的 item 返回 404, 视为 null.
            if (e.getStatusCode().value() == HttpStatus.NOT_FOUND.value()) {
                return null;
            }
            throw e;
        }
        if (body == null || body.isEmpty()) {
            return null;
        }
        return JsonUtil.parseNode(body);
    }


    @Override
    public boolean newFolder(String path, String name) {
        path = StringUtils.trimStartSlashes(path);
        String fullPath = StringUtils.trimEndSlashes(remotePath(toStoragePath(path)));

        String requestUrl;

        if (StringUtils.SLASH.equalsIgnoreCase(fullPath) || "".equalsIgnoreCase(fullPath)) {
            requestUrl = DRIVER_ROOT_URL;
        } else {
            requestUrl = DRIVER_ITEMS_URL;
        }

        HashMap<Object, Object> data = new HashMap<>();
        data.put("name", name);
        data.put("folder", new HashMap<>());
        data.put("@microsoft.graph.conflictBehavior", "replace");

        HttpHeaders headers = getAuthorizationHeaders();
        HttpStatusCode statusCode = restClient().post()
                .uri(requestUrl, getCloud().getGraphEndPoint(), getType(), fullPath)
                .headers(h -> h.addAll(headers))
                .body(data)
                .retrieve()
                .toBodilessEntity()
                .getStatusCode();
        return statusCode.is2xxSuccessful();
    }

    @Override
    public boolean deleteFolder(String path, String name) {
        return deleteFile(path, name);
    }

    @Override
    public boolean deleteFile(String path, String name) {
        String fullPath = remotePath(toStoragePath(path, name));

        HttpHeaders authHeaders = getAuthorizationHeaders();
        HttpStatusCode statusCode = restClient().delete()
                .uri(DRIVER_ITEM_OPERATOR_URL, getCloud().getGraphEndPoint(), getType(), fullPath)
                .headers(headers -> headers.addAll(authHeaders))
                .retrieve()
                .toBodilessEntity()
                .getStatusCode();
        return statusCode.is2xxSuccessful();
    }

    @Override
    public boolean renameFile(String path, String name, String newName) {
        String fullPath = remotePath(toStoragePath(path, name));

        ObjectNode jsonObject = JsonUtil.createObject();
        jsonObject.put("name", newName);

        HttpHeaders headers = getAuthorizationHeaders();
        Boolean success = restClient().method(HttpMethod.PATCH)
                .uri(DRIVER_ITEM_OPERATOR_URL, getCloud().getGraphEndPoint(), getType(), fullPath)
                .headers(h -> h.addAll(headers))
                .contentType(MediaType.APPLICATION_JSON)
                .body(JsonUtil.toJson(jsonObject))
                .exchange((_, response) -> checkOperationResponse("重命名", response));
        return Boolean.TRUE.equals(success);
    }

    @Override
    public boolean renameFolder(String path, String name, String newName) {
        return renameFile(path, name, newName);
    }

    @Override
    public String getUploadUrl(String path, String name, Long size) {
        if (param.isEnableProxyUpload()) {
            return super.getProxyUploadUrl(path, name);
        }
        return getOneDriveUploadUrl(toStoragePath(path).value(), name);
    }

    private String getOneDriveUploadUrl(String path, String name) {
        String fullPath = remotePath(new StoragePath(StringUtils.concat(path, name)));

        HttpHeaders authHeaders = getAuthorizationHeaders();
        ObjectNode requestBody = JsonUtil.createObject();
        requestBody.putObject("item")
                .put("@microsoft.graph.conflictBehavior",
                        UploadConflictStrategyContext.requiresConditionalCreate() ? "fail" : "replace");
        String body = restClient().post()
                .uri(CREATE_UPLOAD_SESSION_URL, getCloud().getGraphEndPoint(), getType(), fullPath)
                .headers(headers -> headers.addAll(authHeaders))
                .contentType(MediaType.APPLICATION_JSON)
                .body(JsonUtil.toJson(requestBody))
                .retrieve()
                .body(String.class);

        if (body == null || body.isEmpty()) {
            throw new SystemException("获取上传地址失败, 返回值为空.");
        }
        ObjectNode responseEntityBody = JsonUtil.parseObjectNode(body);
        if (responseEntityBody == null) {
            throw new SystemException("获取上传地址失败, 返回值为空.");
        }
        String uploadUrl = responseEntityBody.path("uploadUrl").asText(null);
        if (StringUtils.isEmpty(uploadUrl)) {
            throw new SystemException("获取上传地址失败, 返回值缺少 uploadUrl 字段.");
        }
        return uploadUrl;
    }

    /**
     * 因 createUploadSession 不支持 0 字节，故通过简单上传(PUT /content)创建或覆盖一个 0 字节空文件.
     *
     * @param   pathAndName
     *          相对存储源根的文件路径(含文件名)
     */
    private void putEmptyContent(String pathAndName) {
        String fullPath = remotePath(toStoragePath(pathAndName));
        HttpHeaders authHeaders = getAuthorizationHeaders();
        String conflictBehavior = UploadConflictStrategyContext.requiresConditionalCreate() ? "fail" : "replace";
        executeUpload(pathAndName, 0L, restClient().put()
                .uri(PUT_CONTENT_URL + "?@microsoft.graph.conflictBehavior=" + conflictBehavior,
                        getCloud().getGraphEndPoint(), getType(), fullPath)
                .headers(headers -> {
                    headers.addAll(authHeaders);
                    headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
                    headers.setContentLength(0);
                })
                .body(new byte[0]));
    }

    @Override
    public void uploadFile(String pathAndName, InputStream inputStream, Long size) throws IOException {
        if (size == null || size < 0) {
            throw new SystemException("上传到微软云时必须提供文件大小.");
        }
        if (size == 0) {
            // 0 字节空文件: createUploadSession 分片会话不支持 0 字节, 改走简单上传 PUT /content
            putEmptyContent(pathAndName);
            return;
        }
        long contentLength = size;

        String fullPath = toStoragePath(pathAndName).value();
        String folderPath = FileUtils.getParentPath(fullPath);
        String fileName = FileUtils.getName(fullPath);
        String uploadUrl = getOneDriveUploadUrl(folderPath, fileName);

        InputStreamResource bodyResource = new InputStreamResource(inputStream) {
            @Override
            public long contentLength() {
                return contentLength;
            }

            @Override
            public String getFilename() {
                return fileName;
            }
        };

        // 上传走流式客户端(readTimeout=0)，避免大文件上传被「读取超时」打断
        executeUpload(pathAndName, size, streamingRestClient().put()
                .uri(RestClientSupport.toUri(uploadUrl))
                .headers(headers -> {
                    headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
                    headers.setContentLength(contentLength);
                    headers.set(HttpHeaders.CONTENT_RANGE, "bytes 0-" + (contentLength - 1) + StringUtils.SLASH + contentLength);
                })
                .body(bodyResource));
    }

    /**
     * 发送上传请求。非 2xx 响应和请求失败抛出 UploadFileFailSystemException；请求超时（ResourceAccessException
     * 消息含 "Timeout on"）抛出上传超时业务异常。
     *
     * @param   pathAndName
     *          上传文件路径，用于异常信息
     *
     * @param   size
     *          文件大小，用于异常信息
     *
     * @param   request
     *          已设置地址、请求头和请求体的上传请求
     */
    private void executeUpload(String pathAndName, long size, RestClient.RequestHeadersSpec<?> request) {
        try {
            request.exchange((_, response) -> {
                if (!response.getStatusCode().is2xxSuccessful()) {
                    throw new UploadFileFailSystemException(this.getStorageTypeEnum().getDescription(), pathAndName, size,
                            response.getStatusCode().value(), response.getStatusText());
                }
                return null;
            });
        } catch (SystemException e) {
            throw e;
        } catch (Exception e) {
            if (e instanceof ResourceAccessException && e.getMessage() != null && e.getMessage().contains("Timeout on")) {
                throw new BizException(ErrorCode.BIZ_UPLOAD_FILE_TIMEOUT_ERROR);
            }
            throw new UploadFileFailSystemException(this.getStorageTypeEnum().getDescription(), pathAndName, size, 500, e.getMessage(), e);
        }
    }

    /**
     * Graph 返回的 downloadUrl 是短期预签名地址。
     */
    @Override
    protected boolean isDirectDownloadUrlPermanent() {
        return false;
    }

    @Override
    public boolean isProxyDownloadEnabled() {
        return param.isEnableProxyDownload() && StringUtils.isBlank(param.getProxyDomain());
    }

    @Override
    public String getDownloadUrl(String pathAndName) {
        if (isProxyDownloadEnabled()) {
            return getProxyDownloadUrl(pathAndName);
        }
        FileItemResult fileItem = getOriginFileItem(pathAndName);
        if (fileItem == null) {
            throw new NotFoundAccessException(ErrorCode.BIZ_FILE_NOT_EXIST);
        }
        return fileItem.getUrl();
    }

    @Override
    public ResponseEntity<org.springframework.core.io.Resource> downloadToStream(String pathAndName) throws IOException {
        FileItemResult fileItem = getOriginFileItem(pathAndName);
        if (fileItem == null) {
            throw new NotFoundAccessException(ErrorCode.BIZ_FILE_NOT_EXIST);
        }
        Long fileSize = isEffectiveEnableRange(param.isEnableRange(), true) ? fileItem.getSize() : null;
        String fileName = fileItem.getName();
        URI url = RestClientSupport.toUri(fileItem.getUrl());

        // url 转换为 inputStream（使用关闭 Buffering 与日志的 RestClient，避免整包读取）
        streamingRestClient().get()
                .uri(url)
                .exchange((_, response) -> {
                    InputStream inputStream = response.getBody();
                    RequestHolder.writeFile(inputStream, fileName, fileSize, getEffectiveProxyLimitSpeed(), false, param.isProxyLinkForceDownload());
                    return null;
                });
        return null;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void consumeDownloadStream(String pathAndName, DownloadStreamConsumer consumer) {
        FileItemResult fileItem = getOriginFileItem(pathAndName);
        if (fileItem == null) {
            throw new NotFoundAccessException(ErrorCode.BIZ_FILE_NOT_EXIST);
        }
        streamingRestClient().get()
                .uri(RestClientSupport.toUri(fileItem.getUrl()))
                .exchange((_, response) -> {
                    consumeClientHttpResponseBody(response, consumer);
                    return null;
                });
    }

    /**
     * {@inheritDoc}
     *
     * <p>下载地址只在打开时获取一次，地址有效期内的各次区间读取共用该地址。</p>
     */
    @Override
    public RangeReader openRangeReader(String pathAndName) {
        FileItemResult fileItem = getOriginFileItem(pathAndName);
        if (fileItem == null) {
            throw new NotFoundAccessException(ErrorCode.BIZ_FILE_NOT_EXIST);
        }
        URI url = RestClientSupport.toUri(fileItem.getUrl());
        return new RangeReader() {

            @Override
            public int read(long position, byte[] buffer, int offset, int length) throws IOException {
                return readRange(streamingRestClient().get().uri(url), position, buffer, offset, length);
            }

            @Override
            public void close() {
            }

        };
    }

    @Override
    public boolean copyFile(String path, String name, String targetPath, String targetName) {
        String fullPath = remotePath(toStoragePath(path, name));
        ObjectNode jsonObject = buildTransferBody(targetPath, targetName);

        HttpHeaders headers = getAuthorizationHeaders();
        Boolean success = restClient().post()
                .uri(DRIVER_COPY_URL, getCloud().getGraphEndPoint(), getType(), fullPath)
                .headers(h -> h.addAll(headers))
                .contentType(MediaType.APPLICATION_JSON)
                .body(JsonUtil.toJson(jsonObject))
                .exchange((_, response) -> checkOperationResponse("复制", response));
        return Boolean.TRUE.equals(success);
    }

    @Override
    public boolean copyFolder(String path, String name, String targetPath, String targetName) {
        return copyFile(path, name, targetPath, targetName);
    }

    @Override
    public boolean moveFile(String path, String name, String targetPath, String targetName) {
        String fullPath = remotePath(toStoragePath(path, name));
        ObjectNode jsonObject = buildTransferBody(targetPath, targetName);

        HttpHeaders headers = getAuthorizationHeaders();
        Boolean success = restClient().method(HttpMethod.PATCH)
                .uri(DRIVER_ITEM_OPERATOR_URL, getCloud().getGraphEndPoint(), getType(), fullPath)
                .headers(h -> h.addAll(headers))
                .contentType(MediaType.APPLICATION_JSON)
                .body(JsonUtil.toJson(jsonObject))
                .exchange((_, response) -> checkOperationResponse("移动", response));
        return Boolean.TRUE.equals(success);
    }

    /**
     * 构造复制、移动请求体：目标目录按 id 引用，同名时覆盖。
     *
     * @param   targetPath
     *          目标目录，不含存储源基础路径和用户根目录
     *
     * @param   targetName
     *          目标文件名
     *
     * @return  请求体；目标目录不存在时抛出 BIZ_FOLDER_NOT_EXIST
     */
    private ObjectNode buildTransferBody(String targetPath, String targetName) {
        JsonNode targetFolder = getFileOriginInfo(toStoragePath(targetPath).value());
        if (targetFolder == null) {
            throw new BizException(ErrorCode.BIZ_FOLDER_NOT_EXIST);
        }

        ObjectNode jsonObject = JsonUtil.createObject();
        jsonObject.put("name", targetName);
        jsonObject.putObject("parentReference").put("id", targetFolder.get("id").asText());
        jsonObject.put("@microsoft.graph.conflictBehavior", "replace");
        return jsonObject;
    }

    private boolean checkOperationResponse(String operation, ClientHttpResponse response) throws IOException {
        if (response.getStatusCode().is2xxSuccessful()) {
            return true;
        }
        byte[] responseBody = response.getBody().readNBytes(MAX_OPERATION_ERROR_BODY_BYTES + 1);
        String responseText = new String(responseBody, 0,
                Math.min(responseBody.length, MAX_OPERATION_ERROR_BODY_BYTES), StandardCharsets.UTF_8);
        log.warn("Microsoft Drive {}失败, storageId: {}, status: {}, requestId: {}, response: {}{}",
                operation, storageId, response.getStatusCode().value(),
                LogSanitizer.sanitize(response.getHeaders().getFirst("request-id")),
                LogSanitizer.sanitize(responseText).replace('\r', ' ').replace('\n', ' '),
                responseBody.length > MAX_OPERATION_ERROR_BODY_BYTES ? "...[truncated]" : "");
        return false;
    }

    @Override
    public boolean moveFolder(String path, String name, String targetPath, String targetName) {
        return moveFile(path, name, targetPath, targetName);
    }

    /**
     * 获取 Graph API 路径中的驱动器所属段, 对于 OneDrive 或 SharePoint, 此值会不同.
     * @return          OneDrive 为 {@code me}，SharePoint 为 {@code sites/<siteId>} 或 {@code sites/<siteId>/lists/<listId>}
     */
    public abstract String getType();

    /**
     * 存储源所在的微软云区域，决定 Graph 端点、登录端点和全局 OAuth2 应用配置。
     *
     * @return  微软云区域
     */
    protected abstract MicrosoftCloudEnum getCloud();

    public String getClientId() {
        return getCloud().resolveOAuth2Value(zFileProperties, param.getClientId(), ZFileProperties.OAuth2Properties::getClientId);
    }

    public String getRedirectUri() {
        return getCloud().resolveOAuth2Value(zFileProperties, param.getRedirectUri(), ZFileProperties.OAuth2Properties::getRedirectUri);
    }

    public String getClientSecret() {
        return getCloud().resolveOAuth2Value(zFileProperties, param.getClientSecret(), ZFileProperties.OAuth2Properties::getClientSecret);
    }

    /**
     * 刷新当前存储源 AccessToken。微软访问令牌的默认有效期是 60~90 分钟内的随机值，
     * 令牌响应缺少 expires_in 时无法确定到期时间，按刷新失败处理。
     */
    @Override
    public void refreshAccessToken() {
        refreshOAuth2Token(storageId, storageSourceConfigService, null, this::requestToken);
    }


    /**
     * 按当前访问者视角将微软接口返回的 JSON 对象转为 FileItemResult 对象。开启服务端代理下载时，文件的 url
     * 改为按用户根目录 + folderPath + 文件名生成的代理下载地址。
     *
     * @param   jsonObject
     *          JSON 对象
     *
     * @param   folderPath
     *          当前访问者视角的父目录，不含存储源基础路径和用户根目录
     *
     * @return  FileItemResult 对象
     */
    private FileItemResult jsonToUserFileItem(JsonNode jsonObject, String folderPath) {
        FileItemResult fileItemResult = jsonToFileItem(jsonObject, folderPath);
        if (fileItemResult.getType() == FileTypeEnum.FILE && shouldGenerateFileDownloadUrl() && isProxyDownloadEnabled()) {
            fileItemResult.setUrl(getProxyDownloadUrl(toStoragePath(folderPath, fileItemResult.getName()).value()));
        }
        return fileItemResult;
    }


    private FileItemResult jsonToFileItem(JsonNode jsonObject, String folderPath) {
        FileItemResult fileItemResult = new FileItemResult();
        fileItemResult.setName(jsonObject.get("name").asText());
        fileItemResult.setSize(jsonObject.has("size") ? jsonObject.get("size").asLong() : 0L);
        fileItemResult.setTime(jsonObject.has("lastModifiedDateTime") ?
                java.util.Date.from(java.time.Instant.parse(jsonObject.get("lastModifiedDateTime").asText())) : null);

        if (jsonObject.has(ONE_DRIVE_FILE_FLAG)) {
            fileItemResult.setType(FileTypeEnum.FILE);
            if (shouldGenerateFileDownloadUrl()) {
                String originUrl = jsonObject.has("@microsoft.graph.downloadUrl")
                        ? jsonObject.get("@microsoft.graph.downloadUrl").asText()
                        : null;
                if (StringUtils.isNotEmpty(param.getProxyDomain()) && originUrl != null) {
                    originUrl = StringUtils.replaceHost(originUrl, param.getProxyDomain());
                }
                fileItemResult.setUrl(originUrl);
            }
        } else {
            fileItemResult.setType(FileTypeEnum.FOLDER);
        }
        fileItemResult.setPath(folderPath);
        return fileItemResult;
    }


    private HttpHeaders getAuthorizationHeaders() {
        HttpHeaders headers = new HttpHeaders();
        String accessToken = checkExpiredAndGetAccessToken();
        headers.setBearerAuth(accessToken);
        return headers;
    }

    @Override
    public StorageSourceMetadata getStorageSourceMetadata() {
        StorageSourceMetadata storageSourceMetadata = new StorageSourceMetadata();
        if (param.isEnableProxyUpload()) {
            storageSourceMetadata.setUploadType(StorageSourceMetadata.UploadType.PROXY);
        } else {
            storageSourceMetadata.setUploadType(StorageSourceMetadata.UploadType.MICROSOFT);
        }
        storageSourceMetadata.setNeedCreateFolderBeforeUpload(true);
        return storageSourceMetadata;
    }

    /**
     * 用刷新令牌请求微软令牌端点。
     *
     * @param   refreshToken
     *          当前刷新令牌
     *
     * @return  令牌响应 JSON；端点返回非 200 或响应不是 JSON 对象时抛出异常
     */
    private ObjectNode requestToken(String refreshToken) {
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("client_id", getClientId());
        form.put("redirect_uri", getRedirectUri());
        form.put("client_secret", getClientSecret());
        form.put("refresh_token", refreshToken);
        form.put("grant_type", "refresh_token");

        if (log.isDebugEnabled()) {
            log.debug("{} 尝试刷新令牌, 请求参数: {}", getStorageSimpleInfo(),
                    LogSanitizer.sanitize(RestClientSupport.toQueryParams(form)));
        }

        String responseBody = restClient().post()
                .uri(getCloud().getTokenUrl())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(RestClientSupport.toFormData(form))
                .exchange((_, response) -> {
                    String body;
                    try {
                        body = StreamUtils.copyToString(response.getBody(), StandardCharsets.UTF_8);
                    } catch (IOException e) {
                        throw new SystemException("刷新令牌时读取响应失败: " + e.getMessage(), e);
                    }
                    int status = response.getStatusCode().value();
                    if (log.isDebugEnabled()) {
                        log.debug("{} 刷新令牌完成. 响应状态码: {}, 响应摘要: {}",
                                getStorageSimpleInfo(), status, LogSanitizer.summarize(body));
                    }
                    if (status != HttpStatus.OK.value()) {
                        throw new SystemException("刷新令牌失败: " + describeTokenErrorBody(body));
                    }
                    return body;
                });

        ObjectNode jsonBody = JsonUtil.parseObjectNode(responseBody);
        if (jsonBody == null) {
            throw new SystemException("刷新令牌失败: 响应体为空或不是有效 JSON.");
        }
        return jsonBody;
    }

}