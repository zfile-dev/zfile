package im.zhaojun.zfile.module.storage.service.impl;

import im.zhaojun.zfile.module.storage.driver.StoragePath;
import cn.hutool.cache.Cache;
import cn.hutool.cache.CacheUtil;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.RequestHolder;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.storage.controller.helper.BaiduNetdiskUploadUtils;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.BaiduNetdiskParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.StorageSourceConfigService;
import im.zhaojun.zfile.module.storage.service.base.AbstractOAuthRestClientService;
import im.zhaojun.zfile.module.storage.support.BaiduNetdiskApiSupport;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.IOUtils;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpRequest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.support.HttpRequestWrapper;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 百度网盘存储源 Service, 可参考 <a href="https://pan.baidu.com/union/doc/3ksg0s9ye">百度网盘开放平台</a>
 *
 * @author zhaojun
 */
@Service
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
@Slf4j
public class BaiduNetdiskServiceImpl extends AbstractOAuthRestClientService<BaiduNetdiskParam> {

    @Resource
    private StorageSourceConfigService storageSourceConfigService;

    public static final String ACCESS_TOKEN_FIELD_NAME = "access_token";

    /**
     * 访问令牌有效期（秒）。百度网盘访问令牌有效期为 30 天，刷新后仍为 30 天，见
     * <a href="https://pan.baidu.com/union/doc/使用入门/接入授权/授权码模式/">授权码模式授权</a>；令牌响应缺少 expires_in 时按此计算到期时间。
     */
    private static final int ACCESS_TOKEN_EXPIRES_IN = 30 * 24 * 60 * 60;

    /**
     * xpan file 接口地址(list/create/filemanager 等)
     */
    private static final String PAN_FILE_URL = "https://pan.baidu.com/rest/2.0/xpan/file";

    /**
     * xpan multimedia 接口地址(filemetas 查 dlink)
     */
    private static final String PAN_MULTIMEDIA_URL = "https://pan.baidu.com/rest/2.0/xpan/multimedia";

    /**
     * 用户信息接口地址(uinfo 查 vip_type)
     */
    private static final String PAN_UINFO_URL = "https://pan.baidu.com/rest/2.0/xpan/nas";

    /**
     * OAuth token 接口地址(刷新令牌)
     */
    private static final String OAUTH_TOKEN_URL = "https://openapi.baidu.com/oauth/2.0/token";

    /**
     * 列表分页大小, 官方默认与建议上限均为 1000
     */
    public static final int FILE_LIST_LIMIT = 1000;

    /**
     * 下载地址(dlink)缓存: dlink 有效期 8 小时, 缓存 7 小时留出 buffer; key 为含 basePath 的文件全路径
     */
    private final Cache<String, String> DOWNLOAD_URL_CACHE = CacheUtil.newTimedCache(7 * 60 * 60 * 1000, 10 * 60 * 1000);

    /**
     * 会员类型缓存(0 普通用户/1 普通会员/2 超级会员), 决定上传分片大小, 首次上传时懒加载
     */
    private volatile Integer vipTypeCache;

    private String remotePath(StoragePath path) {
        return StringUtils.concat(param.getBasePath(), path.value());
    }

    @Override
    public void init() {
        initTokenCache(storageId, param.getAccessToken(), param.getRefreshToken(), param.getRefreshTokenExpiredAt());
    }

    /**
     * 百度网盘鉴权拦截器: access_token 一律走 URL query 参数而非 Bearer 头, 通过
     * {@link HttpRequestWrapper} 重写 {@code getURI()} 在原请求 URI 上追加(或替换) access_token,
     * token 值经 {@code ensureFreshTokenInfo} 懒刷新; 同时统一设置百度要求的 User-Agent.
     */
    @Override
    protected ClientHttpRequestInterceptor authInterceptor() {
        return (request, body, execution) -> {
            // 先移除旧 token 并保留既有编码，再以严格 Query 编码追加新 token，避免 token 中的加号被解为空格。
            URI uriWithoutToken = UriComponentsBuilder.fromUri(request.getURI())
                    .replaceQueryParam(ACCESS_TOKEN_FIELD_NAME)
                    .build(true)
                    .toUri();
            URI uriWithToken = RestClientSupport.toUri(uriWithoutToken.toString(),
                    Map.of(ACCESS_TOKEN_FIELD_NAME, checkExpiredAndGetAccessToken()));
            HttpRequest wrappedRequest = new HttpRequestWrapper(request) {
                @Override
                public URI getURI() {
                    return uriWithToken;
                }
            };
            wrappedRequest.getHeaders().set(HttpHeaders.USER_AGENT, BaiduNetdiskApiSupport.USER_AGENT);
            return execution.execute(wrappedRequest, body);
        };
    }

    @Override
    protected Double rateLimitQps() {
        return param.getQps();
    }

    @Override
    public List<FileItemResult> fileList(String folderPath) throws Exception {
        String fullPath = remotePath(toStoragePath(folderPath));
        List<FileItemResult> result = new ArrayList<>();
        int start = 0;
        while (true) {
            ArrayNode list = listFolderPage(fullPath, start);
            if (list == null || list.isEmpty()) {
                // 官方 list 接口无 has_more 字段, 返回空页即视为列举完毕
                break;
            }
            for (JsonNode item : list) {
                FileItemResult fileItemResult = BaiduNetdiskApiSupport.listItemToFileItem(item, folderPath);
                fillFileItemDownloadUrl(fileItemResult, folderPath);
                result.add(fileItemResult);
            }
            start += list.size();
        }
        return result;
    }

    /**
     * 请求 list 接口获取目录单页内容.
     *
     * @param   fullPath
     *          含 basePath 的目录全路径
     *
     * @param   start
     *          分页起始位置
     *
     * @return  list 数组, 目录不存在时由 errno -9 翻译为 {@link NotFoundAccessException}
     */
    private ArrayNode listFolderPage(String fullPath, int start) {
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("method", "list");
        query.put("dir", fullPath);
        query.put("start", start);
        query.put("limit", FILE_LIST_LIMIT);
        ObjectNode response = sendGetRequestWithAuth(PAN_FILE_URL, query);
        JsonNode list = response.get("list");
        return list instanceof ArrayNode arrayNode ? arrayNode : null;
    }

    @Override
    public FileItemResult getFileItem(String pathAndName) {
        if (StringUtils.isRootPath(pathAndName)) {
            return buildRootFolderItem();
        }
        String folderPath = FileUtils.getParentPath(pathAndName);
        String name = FileUtils.getName(pathAndName);
        String parentFullPath = remotePath(toStoragePath(folderPath));
        JsonNode itemNode;
        try {
            itemNode = findItemNodeInFolder(parentFullPath, name);
        } catch (NotFoundAccessException e) {
            // 父目录不存在时百度 errno -9 翻译为 NotFoundAccessException, 此处转为 null 以对齐微软/S3
            // 「文件不存在返回 null」契约: 上传冲突预检等调用方以 getFileItem() != null 判存在性, 期望 null 而非 404 异常
            return null;
        }
        if (itemNode == null) {
            return null;
        }
        FileItemResult fileItemResult = BaiduNetdiskApiSupport.listItemToFileItem(itemNode, folderPath);
        fillFileItemDownloadUrl(fileItemResult, folderPath);
        return fileItemResult;
    }

    /**
     * 列举父目录后按 server_filename 精确匹配文件名。
     *
     * @param   parentFullPath
     *          含 basePath 的父目录全路径
     *
     * @param   name
     *          文件名
     *
     * @return  匹配的条目 JSON, 未找到返回 null
     */
    private JsonNode findItemNodeInFolder(String parentFullPath, String name) {
        int start = 0;
        while (true) {
            ArrayNode list = listFolderPage(parentFullPath, start);
            if (list == null || list.isEmpty()) {
                return null;
            }
            for (JsonNode item : list) {
                if (Objects.equals(item.path("server_filename").asText(), name)) {
                    return item;
                }
            }
            start += list.size();
        }
    }

    private FileItemResult buildRootFolderItem() {
        FileItemResult fileItemResult = new FileItemResult();
        fileItemResult.setName("");
        fileItemResult.setType(FileTypeEnum.FOLDER);
        fileItemResult.setPath(StringUtils.SLASH);
        return fileItemResult;
    }

    @Override
    public boolean newFolder(String path, String name) {
        if (StringUtils.length(name) > 255) {
            throw new BizException(ErrorCode.BIZ_FOLDER_NAME_TOO_LONG);
        }
        String fullPath = remotePath(toStoragePath(path, name));

        Map<String, Object> form = new LinkedHashMap<>();
        form.put("path", fullPath);
        form.put("size", 0);
        form.put("isdir", 1);
        form.put("rtype", 0);
        sendPostRequestWithAuth(RestClientSupport.appendQueryParams(PAN_FILE_URL, Map.of("method", "create")), form);
        return true;
    }

    @Override
    public boolean deleteFile(String path, String name) {
        String fullPath = remotePath(toStoragePath(path, name));
        ArrayNode filelist = JsonUtil.createArray();
        filelist.add(fullPath);
        fileManager("delete", filelist, false);
        DOWNLOAD_URL_CACHE.remove(fullPath);
        return true;
    }

    @Override
    public boolean deleteFolder(String path, String name) {
        deleteFile(path, name);
        DOWNLOAD_URL_CACHE.clear();
        return true;
    }

    @Override
    public boolean copyFile(String path, String name, String targetPath, String targetName) {
        fileManagerTransfer("copy", path, name, targetPath, targetName);
        return true;
    }

    @Override
    public boolean copyFolder(String path, String name, String targetPath, String targetName) {
        fileManagerTransfer("copy", path, name, targetPath, targetName);
        return true;
    }

    @Override
    public boolean moveFile(String path, String name, String targetPath, String targetName) {
        fileManagerTransfer("move", path, name, targetPath, targetName);
        DOWNLOAD_URL_CACHE.remove(remotePath(toStoragePath(path, name)));
        return true;
    }

    @Override
    public boolean moveFolder(String path, String name, String targetPath, String targetName) {
        fileManagerTransfer("move", path, name, targetPath, targetName);
        DOWNLOAD_URL_CACHE.clear();
        return true;
    }

    @Override
    public boolean renameFile(String path, String name, String newName) {
        if (StringUtils.length(newName) > 255) {
            throw new BizException(ErrorCode.BIZ_FOLDER_NAME_TOO_LONG);
        }
        String fullPath = remotePath(toStoragePath(path, name));
        ArrayNode filelist = JsonUtil.createArray();
        ObjectNode item = filelist.addObject();
        item.put("path", fullPath);
        // rename 的 newname 传纯文件名
        item.put("newname", newName);
        fileManager("rename", filelist, true);
        DOWNLOAD_URL_CACHE.remove(fullPath);
        return true;
    }

    @Override
    public boolean renameFolder(String path, String name, String newName) {
        renameFile(path, name, newName);
        DOWNLOAD_URL_CACHE.clear();
        return true;
    }

    /**
     * 以 copy/move 语义调用 filemanager, filelist 条目为 {path, dest, newname} 结构,
     * newname 生效, 因此 copyFile 支持复制改名.
     */
    private void fileManagerTransfer(String opera, String path, String name, String targetPath, String targetName) {
        String srcFullPath = remotePath(toStoragePath(path, name));
        String targetFolderFullPath = remotePath(toStoragePath(targetPath));
        ArrayNode filelist = JsonUtil.createArray();
        ObjectNode item = filelist.addObject();
        item.put("path", srcFullPath);
        item.put("dest", targetFolderFullPath);
        item.put("newname", StringUtils.isEmpty(targetName) ? name : targetName);
        fileManager(opera, filelist, true);
    }

    /**
     * 调用 filemanager 文件管理接口(copy/move/rename/delete), 同步模式(async=0).
     *
     * @param   opera
     *          操作类型: copy / move / rename / delete
     *
     * @param   filelist
     *          操作文件列表(JSON 数组, 结构随 opera 变化)
     *
     * @param   withOndup
     *          是否携带 ondup=fail 冲突策略(delete 操作无此参数)
     */
    private void fileManager(String opera, ArrayNode filelist, boolean withOndup) {
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("async", 0);
        if (withOndup) {
            form.put("ondup", "fail");
        }
        form.put("filelist", JsonUtil.toJson(filelist));
        String url = RestClientSupport.appendQueryParams(PAN_FILE_URL, Map.of("method", "filemanager", "opera", opera));
        ObjectNode response = sendPostRequestWithAuth(url, form);
        BaiduNetdiskApiSupport.checkFileManagerInfo(response);
    }

    /**
     * 百度网盘下载必须经服务端中转.
     */
    @Override
    public boolean isProxyDownloadEnabled() {
        return true;
    }

    /**
     * 百度网盘上传必须经服务端中转.
     */
    @Override
    public boolean isProxyUploadEnabled() {
        return true;
    }

    @Override
    public String getDownloadUrl(String pathAndName) {
        return getProxyDownloadUrl(pathAndName, true);
    }

    @Override
    public String getUploadUrl(String path, String name, Long size) {
        return super.getProxyUploadUrl(path, name);
    }

    @Override
    public void uploadFile(String pathAndName, InputStream inputStream, Long size) throws Exception {
        if (size != null && size == 0L) {
            // 百度网盘上传协议(precreate/superfile2/create)结构性不支持 0 字节文件
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION, "百度网盘不支持上传空文件: " + pathAndName);
        }
        File tempFile = File.createTempFile("baidu-netdisk-upload-", ".tmp");
        try {
            // 先落临时文件: 三步分片协议需要预先单遍计算整文件 md5、分片 md5 与 slice-md5
            try (FileOutputStream fos = new FileOutputStream(tempFile)) {
                IOUtils.copy(inputStream, fos);
            }
            if (tempFile.length() == 0) {
                throw new BizException(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION, "百度网盘不支持上传空文件: " + pathAndName);
            }
            String fullPath = remotePath(toStoragePath(pathAndName));
            BaiduNetdiskUploadUtils.uploadFile(tempFile, fullPath, getVipType(), this::checkExpiredAndGetAccessToken);
            // rtype=3 覆盖上传后原文件 fs_id 已变化, 主动失效旧 dlink 缓存
            DOWNLOAD_URL_CACHE.remove(fullPath);
        } finally {
            boolean deleted = tempFile.delete();
            if (!deleted) {
                log.warn("上传百度网盘后无法删除临时文件: {}", tempFile.getAbsolutePath());
            }
        }
    }

    /**
     * 获取并缓存当前账号的会员类型(0 普通用户/1 普通会员/2 超级会员), 决定上传分片大小.
     * 获取失败时本次按普通用户(4MB 分片, 对任何账号均合法)处理, 不缓存失败结果.
     *
     * @return  会员类型
     */
    private Integer getVipType() {
        Integer cached = vipTypeCache;
        if (cached != null) {
            return cached;
        }
        synchronized (this) {
            if (vipTypeCache != null) {
                return vipTypeCache;
            }
            try {
                ObjectNode response = sendGetRequestWithAuth(PAN_UINFO_URL, Map.of("method", "uinfo"));
                vipTypeCache = response.path("vip_type").asInt(0);
                return vipTypeCache;
            } catch (Exception e) {
                log.warn("存储源 {} 获取百度网盘会员类型失败, 本次按普通用户(4MB 分片)处理", storageId, e);
                return 0;
            }
        }
    }

    @Override
    public ResponseEntity<org.springframework.core.io.Resource> downloadToStream(String pathAndName) throws Exception {
        String fullPath = remotePath(new StoragePath(pathAndName));
        String dlink = DOWNLOAD_URL_CACHE.get(fullPath, () -> getDlinkByFullPath(fullPath));

        HttpServletRequest request = RequestHolder.getRequest();
        boolean enableRange = isEffectiveEnableRange(param.isEnableRange(), true);
        executeWithTranslate(() -> {
            streamingRestClient().get()
                    // 鉴权拦截器在 query 追加 access_token 并设置 User-Agent: pan.baidu.com，dlink 下载缺少任一项都会被拒绝
                    // dlink 为百度返回的完整 URL, 转 URI 传入避免 RestClient 二次编码(同 fsids 双编码问题)
                    .uri(URI.create(dlink))
                    .header(HttpHeaders.ACCEPT_ENCODING, "identity")
                    .headers(headers -> {
                        if (enableRange) {
                            String rangeHeader = request.getHeader(HttpHeaders.RANGE);
                            if (StringUtils.isNotBlank(rangeHeader)) {
                                headers.set(HttpHeaders.RANGE, rangeHeader);
                            }
                        }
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
        String dlink = DOWNLOAD_URL_CACHE.get(fullPath, () -> getDlinkByFullPath(fullPath));
        executeWithTranslate(() -> {
            streamingRestClient().get()
                    .uri(URI.create(dlink))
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
     * <p>dlink 只在打开时解析一次，各次区间读取共用该地址；access_token 和 dlink 要求的 User-Agent 由鉴权拦截器附加。</p>
     */
    @Override
    public RangeReader openRangeReader(String pathAndName) {
        String fullPath = remotePath(new StoragePath(pathAndName));
        URI dlink = URI.create(DOWNLOAD_URL_CACHE.get(fullPath, () -> getDlinkByFullPath(fullPath)));
        return new RangeReader() {

            @Override
            public int read(long position, byte[] buffer, int offset, int length) throws IOException {
                return readRange(streamingRestClient().get().uri(dlink), position, buffer, offset, length);
            }

            @Override
            public void close() {
            }

        };
    }

    /**
     * 查询文件 dlink: 先 list 父目录定位 fs_id, 再经 filemetas 接口取 dlink.
     * dlink 有效期 8 小时, 下载请求需在 query 追加 access_token 并携带 User-Agent: pan.baidu.com
     *
     * @param   fullPath
     *          含 basePath 的文件全路径
     *
     * @return  dlink 下载地址
     */
    private String getDlinkByFullPath(String fullPath) {
        String name = FileUtils.getName(fullPath);
        String parentFullPath = FileUtils.getParentPath(fullPath);
        JsonNode itemNode = findItemNodeInFolder(parentFullPath, name);
        if (itemNode == null || itemNode.path("isdir").asInt(0) == 1) {
            throw new NotFoundAccessException(ErrorCode.BIZ_FILE_NOT_EXIST);
        }
        long fsId = itemNode.path("fs_id").asLong();

        Map<String, Object> query = new LinkedHashMap<>();
        query.put("method", "filemetas");
        query.put("fsids", "[" + fsId + "]");
        query.put("dlink", 1);
        ObjectNode response = sendGetRequestWithAuth(PAN_MULTIMEDIA_URL, query);
        JsonNode list = response.get("list");
        if (list == null || list.isEmpty() || !list.get(0).hasNonNull("dlink")) {
            throw new NotFoundAccessException(ErrorCode.BIZ_FILE_NOT_EXIST);
        }
        return list.get(0).get("dlink").asText();
    }

    @Override
    public void refreshAccessToken() {
        refreshOAuth2Token(storageId, storageSourceConfigService, ACCESS_TOKEN_EXPIRES_IN, this::requestToken);
    }

    /**
     * 用刷新令牌请求百度令牌接口。百度刷新令牌只能使用一次，换到的新令牌须立即保存，后续刷新才能使用新值。
     *
     * @param   refreshToken
     *          当前刷新令牌
     *
     * @return  令牌响应 JSON；请求失败或响应缺少 access_token 时抛出异常
     */
    private ObjectNode requestToken(String refreshToken) {
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("grant_type", "refresh_token");
        query.put("refresh_token", refreshToken);
        query.put("client_id", param.getAppKey());
        query.put("client_secret", param.getSecretKey());
        String requestUrl = RestClientSupport.appendQueryParams(OAUTH_TOKEN_URL, query);

        String responseBody = executeTokenRequest("刷新令牌失败", () -> plainRestClient().get()
                .uri(RestClientSupport.toUri(requestUrl))
                .headers(headers -> headers.set(HttpHeaders.USER_AGENT, BaiduNetdiskApiSupport.USER_AGENT))
                .retrieve()
                .body(String.class));

        ObjectNode jsonObject = JsonUtil.parseObjectNode(responseBody);
        if (jsonObject == null || !jsonObject.hasNonNull(ACCESS_TOKEN_FIELD_NAME)) {
            // 百度也会以 200 返回 OAuth 错误响应
            throw new SystemException("刷新令牌失败: " + describeTokenErrorBody(responseBody));
        }
        return jsonObject;
    }

    /**
     * 发送请求并按 errno 校验响应: GET 时参数拼入 query, POST 时 url 自带 query、参数走 form body.
     * access_token 与 User-Agent 由鉴权拦截器统一处理.
     */
    private ObjectNode sendRequest(String url, HttpMethod httpMethod, Map<String, Object> params) {
        String requestUrl = httpMethod == HttpMethod.GET ? RestClientSupport.appendQueryParams(url, params) : url;

        RestClient.RequestBodySpec requestSpec = restClient().method(httpMethod)
                .uri(RestClientSupport.toUri(requestUrl));
        if (httpMethod != HttpMethod.GET) {
            requestSpec.headers(headers -> headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED));
            requestSpec.body(RestClientSupport.toFormData(params));
        }

        ResponseEntity<String> responseEntity;
        try {
            responseEntity = requestSpec.retrieve().toEntity(String.class);
        } catch (RestClientResponseException e) {
            String errorBodyText = e.getResponseBodyAsString();
            String failure = "请求百度网盘接口失败, 状态码: " + e.getStatusCode().value()
                    + ", 响应摘要: " + LogSanitizer.summarize(errorBodyText);
            // 部分错误(如频控)可能伴随非 2xx 状态码返回 errno 错误体, 优先按 errno 翻译; 网关错误页等非 JSON 体只保留状态码
            ObjectNode errorBody;
            try {
                errorBody = JsonUtil.parseObjectNode(errorBodyText);
            } catch (RuntimeException parseError) {
                throw new SystemException(failure, e);
            }
            if (errorBody != null && errorBody.path("errno").asInt(0) != 0) {
                BaiduNetdiskApiSupport.checkResponse(errorBody);
            }
            throw new SystemException(failure, e);
        } catch (RestClientException e) {
            throw new SystemException("请求百度网盘接口失败: " + e.getMessage(), e);
        }

        String responseBody = responseEntity.getBody();
        ObjectNode jsonObject;
        try {
            jsonObject = JsonUtil.parseObjectNode(responseBody);
        } catch (RuntimeException e) {
            throw new SystemException("请求百度网盘接口失败, 响应体解析失败: " + LogSanitizer.summarize(responseBody), e);
        }
        if (jsonObject == null) {
            throw new SystemException("请求百度网盘接口失败, 响应体解析失败: " + LogSanitizer.summarize(responseBody));
        }
        BaiduNetdiskApiSupport.checkResponse(jsonObject);
        return jsonObject;
    }

    private ObjectNode sendGetRequestWithAuth(String url, Map<String, Object> query) {
        return sendRequest(url, HttpMethod.GET, query);
    }

    private ObjectNode sendPostRequestWithAuth(String url, Map<String, Object> form) {
        return sendRequest(url, HttpMethod.POST, form);
    }

    @Override
    public StorageSourceMetadata getStorageSourceMetadata() {
        StorageSourceMetadata storageSourceMetadata = new StorageSourceMetadata();
        storageSourceMetadata.setUploadType(StorageSourceMetadata.UploadType.PROXY);
        return storageSourceMetadata;
    }

    @Override
    public StorageTypeEnum getStorageTypeEnum() {
        return StorageTypeEnum.BAIDU_NETDISK;
    }

    @Override
    public void destroy() {
        DOWNLOAD_URL_CACHE.clear();
    }

}