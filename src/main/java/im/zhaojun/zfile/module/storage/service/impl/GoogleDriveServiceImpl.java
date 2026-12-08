package im.zhaojun.zfile.module.storage.service.impl;

import im.zhaojun.zfile.module.storage.service.query.model.BrowseDirectory;
import cn.hutool.core.convert.Convert;
import cn.hutool.core.exceptions.ExceptionUtil;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.RequestHolder;
import im.zhaojun.zfile.core.util.RequestUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.storage.driver.StoragePath;
import im.zhaojun.zfile.module.storage.driver.google.GoogleDriveExportFormat;
import im.zhaojun.zfile.module.storage.driver.google.GoogleDriveStorageBrowser;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.GoogleDriveParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.StorageSourceConfigService;
import im.zhaojun.zfile.module.storage.service.base.AbstractOAuthRestClientService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * @author zhaojun
 */
@Service
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
@Slf4j
public class GoogleDriveServiceImpl extends AbstractOAuthRestClientService<GoogleDriveParam> {

    private static final String FOLDER_MIME_TYPE = "application/vnd.google-apps.folder";

    private static final String GOOGLE_WORKSPACE_MIME_TYPE_PREFIX = "application/vnd.google-apps.";

    private static final String DRIVE_FILE_URL = "https://www.googleapis.com/drive/v3/files";

    /**
     * 写操作的查询参数，使共享云端硬盘中的文件也能被修改。
     */
    private static final String SUPPORTS_ALL_DRIVES_QUERY = "?supportsAllDrives=true";


    private static final String DRIVE_FILE_UPLOAD_URL = "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&supportsAllDrives=true";

    /**
     * 刷新 AccessToken URL
     */
    private static final String REFRESH_TOKEN_URL = "https://oauth2.googleapis.com/token";

    @jakarta.annotation.Resource
    private StorageSourceConfigService storageSourceConfigService;

    @Override
    public void init() {
        initTokenCache(storageId, param.getAccessToken(), param.getRefreshToken(), param.getRefreshTokenExpiredAt());
    }

    @Override
    protected ClientHttpRequestInterceptor authInterceptor() {
        return (request, body, execution) -> {
            request.getHeaders().setBearerAuth(checkExpiredAndGetAccessToken());
            return execution.execute(request, body);
        };
    }

    private void processDownloadResponse(String pathAndName, ClientHttpResponse clientResponse, boolean rangeEnabled) {
        try {
            HttpStatusCode statusCode = clientResponse.getStatusCode();
            if (statusCode.isError()) {
                throw downloadFailure(clientResponse);
            }

            String contentLengthHeader = clientResponse.getHeaders().getFirst(HttpHeaders.CONTENT_LENGTH);
            Long contentLength = StringUtils.isEmpty(contentLengthHeader) ? null : Convert.toLong(contentLengthHeader, null);
            String contentRange = clientResponse.getHeaders().getFirst(HttpHeaders.CONTENT_RANGE);

            HttpServletResponse response = RequestHolder.getResponse();
            response.setStatus(statusCode.value());
            String contentEncoding = clientResponse.getHeaders().getFirst(HttpHeaders.CONTENT_ENCODING);
            if (StringUtils.isNotEmpty(contentEncoding)) {
                response.setHeader(HttpHeaders.CONTENT_ENCODING, contentEncoding);
            }

            boolean partialContentFromInputStream = statusCode.value() == HttpStatus.PARTIAL_CONTENT.value();
            try (InputStream inputStream = clientResponse.getBody()) {
                String fileName = FileUtils.getName(pathAndName);
                Long totalSize = rangeEnabled && param.isEnableRange()
                        ? RequestUtils.resolveTotalSizeFromContentRange(contentRange, contentLength)
                        : null;
                RequestHolder.writeFile(inputStream, fileName, totalSize, getEffectiveProxyLimitSpeed(), partialContentFromInputStream, param.isProxyLinkForceDownload());
            }
        } catch (IOException e) {
            throw ExceptionUtil.wrapRuntime(e);
        }
    }

    private GoogleDriveStorageBrowser browser() {
        boolean sharedWithMe = param.isEnableSharedWithMe() && StringUtils.isEmpty(param.getDriveId())
                && StringUtils.isRootPath(getCurrentUserBasePath())
                && !StorageContextFlag.CONNECTION_PROBE.isActive() && !StorageContextFlag.ROOT_BROWSE.isActive();
        return new GoogleDriveStorageBrowser(restClient(), param.getBasePath(), param.getDriveId(),
                sharedWithMe, shouldGenerateFileDownloadUrl());
    }

    private String getIdByPath(String visiblePath) {
        return requireId(toStoragePath(visiblePath));
    }

    private String requireId(StoragePath path) {
        return executeWithTranslate(() -> browser().requireId(path));
    }

    private void checkSharedWithMeWritable(String visiblePath) {
        if (browser().isSharedWithMePath(toStoragePath(visiblePath))) {
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION);
        }
    }

    @Override
    public List<FileItemResult> fileList(String visibleFolderPath) {
        return listForBrowse(new BrowseDirectory(getCurrentUserBasePath(), visibleFolderPath));
    }

    @Override
    public List<FileItemResult> listForBrowse(BrowseDirectory location) {
        StoragePath directory = location.getStoragePath();
        var entries = executeWithTranslate(() -> browser().list(directory, StorageContextFlag.FOLDERS_ONLY.isActive()));
        return toFileList(entries, location.getVisiblePath(), directory, shouldGenerateFileDownloadUrl());
    }

    @Override
    public FileItemResult getFileItem(String visiblePath) {
        StoragePath path = toStoragePath(visiblePath);
        var entry = executeWithTranslate(() -> browser().stat(path));
        if (entry == null) {
            return null;
        }
        String parent = FileUtils.getParentPath(visiblePath);
        FileItemResult item = toFileItem(entry, parent);
        if (entry.type() == FileTypeEnum.FILE && shouldGenerateFileDownloadUrl()) {
            item.setUrl(getDownloadUrl(path.value()));
        }
        return item;
    }

    @Override
    public boolean newFolder(String path, String name) {
        checkSharedWithMeWritable(StringUtils.concat(path, name));
        ObjectNode body = JsonUtil.createObject();
        body.put("name", name);
        body.put("mimeType", FOLDER_MIME_TYPE);
        body.set("parents", JsonUtil.toJsonNode(Collections.singletonList(getIdByPath(path))));

        executeWithTranslate(() -> {
            restClient().post()
                    .uri(DRIVE_FILE_URL + SUPPORTS_ALL_DRIVES_QUERY)
                    .headers(headers -> headers.setContentType(MediaType.APPLICATION_JSON))
                    .body(JsonUtil.toJson(body))
                    .retrieve()
                    .toBodilessEntity();
            return null;
        });
        return true;
    }

    @Override
    public boolean deleteFile(String path, String name) {
        String pathAndName = StringUtils.concat(path, name);
        checkSharedWithMeWritable(pathAndName);
        String fileId = getIdByPath(pathAndName);
        executeWithTranslate(() -> {
            restClient().delete()
                    .uri(DRIVE_FILE_URL + StringUtils.SLASH + fileId + SUPPORTS_ALL_DRIVES_QUERY)
                    .retrieve()
                    .toBodilessEntity();
            return null;
        });
        return true;
    }

    @Override
    public boolean deleteFolder(String path, String name) {
        return deleteFile(path, name);
    }

    @Override
    public boolean renameFile(String path, String name, String newName) {
        String pathAndName = StringUtils.concat(path, name);
        checkSharedWithMeWritable(pathAndName);
        String fileId = getIdByPath(pathAndName);
        ObjectNode body = JsonUtil.createObject();
        body.put("name", newName);

        executeWithTranslate(() -> {
            restClient().method(HttpMethod.PATCH)
                    .uri(DRIVE_FILE_URL + StringUtils.SLASH + fileId + SUPPORTS_ALL_DRIVES_QUERY)
                    .headers(headers -> headers.setContentType(MediaType.APPLICATION_JSON))
                    .body(JsonUtil.toJson(body))
                    .retrieve()
                    .toBodilessEntity();
            return null;
        });

        return true;
    }

    @Override
    public boolean renameFolder(String path, String name, String newName) {
        return renameFile(path, name, newName);
    }


    @Override
    public String getUploadUrl(String path, String name, Long size) {
        checkSharedWithMeWritable(StringUtils.concat(path, name));
        return super.getProxyUploadUrl(path, name);
    }


    @Override
    public void uploadFile(String pathAndName, InputStream inputStream, Long size) {
        checkSharedWithMeWritable(pathAndName);
        String fileName = FileUtils.getName(pathAndName);
        String folderName = FileUtils.getParentPath(pathAndName);

        ObjectNode metadataNode = JsonUtil.createObject();
        metadataNode.put("name", fileName);
        metadataNode.set("parents", JsonUtil.toJsonNode(Collections.singletonList(getIdByPath(folderName))));
        String jsonString = JsonUtil.toJson(metadataNode);

        MultiValueMap<String, Object> requestBody = new LinkedMultiValueMap<>();
        HttpHeaders metadataHeaders = new HttpHeaders();
        metadataHeaders.setContentType(MediaType.APPLICATION_JSON);
        requestBody.add("metadata", new HttpEntity<>(jsonString, metadataHeaders));

        HttpHeaders fileHeaders = new HttpHeaders();
        fileHeaders.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        fileHeaders.setContentDisposition(ContentDisposition.formData().name("media").filename(fileName, StandardCharsets.UTF_8).build());
        // 必须使用 InputStreamResource 本身: 其子类会让消息转换器为计算 Content-Length 先读完输入流
        requestBody.add("media", new HttpEntity<>(new InputStreamResource(inputStream), fileHeaders));

            executeWithTranslate(() -> {
                // 上传走流式客户端(readTimeout=0)，避免大文件上传被「读取超时」打断
                streamingRestClient().post()
                        .uri(DRIVE_FILE_UPLOAD_URL)
                        .headers(headers -> headers.setContentType(MediaType.MULTIPART_RELATED))
                        .body(requestBody)
                        .retrieve()
                        .toBodilessEntity();
                return null;
        });
    }

    /**
     * 未配置加速域名时由服务端代理下载；配置后经加速域名中转下载。
     *
     * @return  未配置加速域名时允许访问服务端代理下载入口
     */
    @Override
    public boolean isProxyDownloadEnabled() {
        return StringUtils.isBlank(param.getDomain());
    }

    /**
     * Google Drive 上传使用服务端中转的 multipart 协议。
     *
     * @return  始终允许服务端代理上传
     */
    @Override
    public boolean isProxyUploadEnabled() {
        return true;
    }

    @Override
    public String getDownloadUrl(String pathAndName) {
        return super.getProxyDownloadUrl(pathAndName, true);
    }

    @Override
    public ResponseEntity<Resource> downloadToStream(String pathAndName) {
        String fileId = requireId(new StoragePath(pathAndName));
        JsonNode fileMetadata = executeWithTranslate(() -> browser().getGoogleDriveFileMetadata(fileId));
        String mimeType = fileMetadata == null ? null : fileMetadata.path("mimeType").asText(null);
        GoogleDriveExportFormat exportFormat = GoogleDriveExportFormat.forMimeType(mimeType);
        if (mimeType != null && mimeType.startsWith(GOOGLE_WORKSPACE_MIME_TYPE_PREFIX) && exportFormat == null) {
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION, "当前 Google Workspace 文件类型暂不支持导出: " + mimeType);
        }

        HttpServletRequest request = RequestHolder.getRequest();
        boolean rangeEnabled = exportFormat == null;
        URI downloadUri = buildDownloadUri(fileId, exportFormat);
        String responseFileName = exportFormat == null
                ? pathAndName
                : exportFormat.filename(pathAndName);

        executeWithTranslate(() -> {
            streamingRestClient().get()
                    .uri(downloadUri)
                    .headers(headers -> {
                        if (rangeEnabled && param.isEnableRange()) {
                            String rangeHeader = request.getHeader(HttpHeaders.RANGE);
                            if (StringUtils.isNotEmpty(rangeHeader)) {
                                headers.set(HttpHeaders.RANGE, rangeHeader);
                            }
                        }
                    })
                    .exchange((clientRequest, clientResponse) -> {
                        processDownloadResponse(responseFileName, clientResponse, rangeEnabled);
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
        String fileId = requireId(new StoragePath(pathAndName));
        JsonNode fileMetadata = executeWithTranslate(() -> browser().getGoogleDriveFileMetadata(fileId));
        String mimeType = fileMetadata == null ? null : fileMetadata.path("mimeType").asText(null);
        GoogleDriveExportFormat exportFormat = GoogleDriveExportFormat.forMimeType(mimeType);
        if (mimeType != null && mimeType.startsWith(GOOGLE_WORKSPACE_MIME_TYPE_PREFIX) && exportFormat == null) {
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION, "当前 Google Workspace 文件类型暂不支持导出: " + mimeType);
        }
        URI downloadUri = buildDownloadUri(fileId, exportFormat);
        executeWithTranslate(() -> {
            streamingRestClient().get()
                    .uri(downloadUri)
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
     * <p>按原文件内容读取；Google Workspace 文档只能整体导出，对其区间读取会以上游错误失败。</p>
     */
    @Override
    public RangeReader openRangeReader(String pathAndName) {
        URI downloadUri = buildDownloadUri(requireId(new StoragePath(pathAndName)), null);
        return new RangeReader() {

            @Override
            public int read(long position, byte[] buffer, int offset, int length) throws IOException {
                return readRange(streamingRestClient().get().uri(downloadUri), position, buffer, offset, length);
            }

            @Override
            public void close() {
            }

        };
    }

    private URI buildDownloadUri(String fileId, GoogleDriveExportFormat exportFormat) {
        if (exportFormat == null) {
            return URI.create(DRIVE_FILE_URL + StringUtils.SLASH + fileId + "?alt=media");
        }
        return UriComponentsBuilder.fromUriString(DRIVE_FILE_URL + StringUtils.SLASH + fileId + "/export")
                .queryParam("mimeType", exportFormat.mimeType())
                .build()
                .encode()
                .toUri();
    }

    @Override
    public boolean copyFile(String path, String name, String targetPath, String targetName) {
        checkSharedWithMeWritable(StringUtils.concat(targetPath, targetName));
        String srcPathAndName = StringUtils.concat(path, name);
        String srcFileId = getIdByPath(srcPathAndName);

        ObjectNode body = JsonUtil.createObject();
        body.put("name", targetName);
        body.set("parents", JsonUtil.toJsonNode(Collections.singletonList(getIdByPath(targetPath))));

        executeWithTranslate(() -> {
            restClient().post()
                    .uri(DRIVE_FILE_URL + StringUtils.SLASH + srcFileId + "/copy" + SUPPORTS_ALL_DRIVES_QUERY)
                    .headers(headers -> headers.setContentType(MediaType.APPLICATION_JSON))
                    .body(JsonUtil.toJson(body))
                    .retrieve()
                    .toBodilessEntity();
            return null;
        });

        return true;
    }

    @Override
    public boolean copyFolder(String path, String name, String targetPath, String targetName) {
        throw new BizException(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION);
    }

    @Override
    public boolean moveFile(String path, String name, String targetPath, String targetName) {
        String pathAndName = StringUtils.concat(path, name);
        checkSharedWithMeWritable(pathAndName);
        checkSharedWithMeWritable(StringUtils.concat(targetPath, targetName));
        String fileId = getIdByPath(pathAndName);

        Map<String, Object> queryParams = new LinkedHashMap<>();
        queryParams.put("addParents", getIdByPath(targetPath));
        queryParams.put("removeParents", getIdByPath(path));
        queryParams.put("supportsAllDrives", true);
        URI requestUri = RestClientSupport.toUri(DRIVE_FILE_URL + StringUtils.SLASH + fileId, queryParams);

        // files.update 可同时修改 parents 与 name，目标名称不为空且与原名不同时一并重命名
        String renameBody = StringUtils.isBlank(targetName) || name.equals(targetName)
                ? null
                : JsonUtil.toJson(JsonUtil.createObject().put("name", targetName));

        executeWithTranslate(() -> {
            RestClient.RequestBodySpec request = restClient().method(HttpMethod.PATCH).uri(requestUri);
            if (renameBody != null) {
                request.headers(headers -> headers.setContentType(MediaType.APPLICATION_JSON)).body(renameBody);
            }
            request.retrieve()
                    .toBodilessEntity();
            return null;
        });

        return true;
    }

    @Override
    public boolean moveFolder(String path, String name, String targetPath, String targetName) {
        return moveFile(path, name, targetPath, targetName);
    }

    @Override
    public StorageTypeEnum getStorageTypeEnum() {
        return StorageTypeEnum.GOOGLE_DRIVE;
    }

    /**
     * 用刷新令牌请求 Google 令牌端点。
     *
     * @param   refreshToken
     *          当前刷新令牌
     *
     * @return  令牌响应 JSON；端点返回非 200 或响应不是 JSON 对象时抛出异常
     */
    private ObjectNode requestToken(String refreshToken) {
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("client_id", param.getClientId());
        form.put("client_secret", param.getClientSecret());
        form.put("refresh_token", refreshToken);
        form.put("grant_type", "refresh_token");
        form.put("access_type", "offline");

        if (log.isDebugEnabled()) {
            log.debug("{} 尝试刷新令牌, 请求参数: {}", getStorageSimpleInfo(),
                    LogSanitizer.sanitize(RestClientSupport.toQueryParams(form)));
        }

        ResponseEntity<String> responseEntity = executeTokenRequest("Google 令牌刷新失败", () -> plainRestClient().post()
                .uri(REFRESH_TOKEN_URL)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(RestClientSupport.toFormData(form))
                .retrieve()
                .toEntity(String.class));

        String responseBody = responseEntity.getBody();
        int responseStatus = responseEntity.getStatusCode().value();

        if (log.isDebugEnabled()) {
            log.debug("{} 刷新令牌完成. 响应状态码: {}, 响应摘要: {}",
                    getStorageSimpleInfo(), responseStatus, LogSanitizer.summarize(responseBody));
        }

        if (responseStatus != HttpStatus.OK.value()) {
            throw new SystemException("刷新令牌失败: " + LogSanitizer.summarize(responseBody));
        }

        return JsonUtil.parseObjectNodeRequired(responseBody);
    }

    /**
     * 刷新当前存储源 AccessToken。Google 令牌响应的 expires_in 没有公布的默认值，缺少时按刷新失败处理。
     */
    @Override
    public void refreshAccessToken() {
        refreshOAuth2Token(storageId, storageSourceConfigService, null, this::requestToken);
    }

    @Override
    public StorageSourceMetadata getStorageSourceMetadata() {
        StorageSourceMetadata storageSourceMetadata = new StorageSourceMetadata();
        storageSourceMetadata.setUploadType(StorageSourceMetadata.UploadType.PROXY);
        storageSourceMetadata.setSupportCopyFolder(false);
        return storageSourceMetadata;
    }

}