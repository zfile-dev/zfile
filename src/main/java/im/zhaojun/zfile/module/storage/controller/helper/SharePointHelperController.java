package im.zhaojun.zfile.module.storage.controller.helper;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.biz.APIHttpRequestBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.storage.model.enums.MicrosoftCloudEnum;
import im.zhaojun.zfile.module.storage.model.request.SharePointSearchSitesRequest;
import im.zhaojun.zfile.module.storage.model.request.SharePointSiteListsRequest;
import im.zhaojun.zfile.module.storage.model.result.SharepointSiteListResult;
import im.zhaojun.zfile.module.storage.model.result.SharepointSiteResult;
import im.zhaojun.zfile.module.storage.service.NetworkProxyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.*;

/**
 * SharePoint 工具类
 *
 * @author zhaojun
 */
@Tag(name = "SharePoint 工具辅助模块")
@Controller
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin/tools/sharepoint")
public class SharePointHelperController {

    private static final String SHAREPOINT_LIST_TEMPLATE_DOCUMENT_LIBRARY = "documentLibrary";

    private static final String SHAREPOINT_LIST_TYPE_DOCUMENT = "文档";

    @Resource
    private NetworkProxyService networkProxyService;

    @PostMapping("/getSites")
    @ResponseBody
    @ApiOperationSupport(order = 1)
    @Operation(summary = "获取网站列表")
    public AjaxJson<List<SharepointSiteResult>> getSites(@Valid @RequestBody SharePointSearchSitesRequest searchSitesRequest) {
        List<SharepointSiteResult> sites = new ArrayList<>();

        String requestUrl = getSearchSiteUrlByType(searchSitesRequest.getType());

        RestClient restClient = createRestClient(searchSitesRequest.getProxyId());
        HashMap<String, Object> queryParams = new HashMap<>();
        queryParams.put("search", " ");
        ObjectNode rootObject = requestJson(restClient.get().uri(RestClientSupport.toUri(requestUrl, queryParams)),
                searchSitesRequest.getAccessToken(),
                (status, responseBody, cause) -> new APIHttpRequestBizException(
                        ErrorCode.BIZ_AUTO_GET_SHARE_POINT_SITES_ERROR, requestUrl, status, responseBody, cause));
        ArrayNode valueArray = (ArrayNode) rootObject.get("value");
        for (int i = 0; i < valueArray.size(); i++) {
            SharepointSiteResult sharepointSiteResult = JsonUtil.treeToValue(valueArray.get(i), SharepointSiteResult.class);
            sites.add(sharepointSiteResult);
        }

        return AjaxJson.getSuccessData(sites);
    }

    @PostMapping("/getSiteLists")
    @ResponseBody
    @ApiOperationSupport(order = 2)
    @Operation(summary = "获取网站下的文档库")
    public AjaxJson<List<SharepointSiteListResult>> getSites(@Valid @RequestBody SharePointSiteListsRequest sharePointSiteListsRequest) {
        List<SharepointSiteListResult> sites = new ArrayList<>();

        String siteId = sharePointSiteListsRequest.getSiteId();

        String[] siteIdSplit = siteId.split(",");
        if (siteIdSplit.length > 1) {
            siteId = siteIdSplit[1];
        }

        String requestUrl = getSiteListsUrlByType(sharePointSiteListsRequest.getType(), siteId);

        RestClient restClient = createRestClient(sharePointSiteListsRequest.getProxyId());
        ObjectNode rootObject = requestJson(restClient.get().uri(requestUrl), sharePointSiteListsRequest.getAccessToken(),
                (status, responseBody, cause) -> new APIHttpRequestBizException(
                        ErrorCode.BIZ_AUTO_GET_SHARE_POINT_SITES_ERROR, requestUrl, status, responseBody, cause));
        ArrayNode valueArray = (ArrayNode) rootObject.get("value");
        for (int i = 0; i < valueArray.size(); i++) {
            // 存储源经 lists/{listId}/drive 访问文件，只有文档库才有驱动器；隐藏的系统文档库不供选择。
            JsonNode listFacet = valueArray.get(i).path("list");
            if (!SHAREPOINT_LIST_TEMPLATE_DOCUMENT_LIBRARY.equals(listFacet.path("template").asText())
                    || listFacet.path("hidden").asBoolean()) {
                continue;
            }
            SharepointSiteListResult sharepointSiteListResult = JsonUtil.treeToValue(valueArray.get(i), SharepointSiteListResult.class);

            if (Objects.equals(SHAREPOINT_LIST_TYPE_DOCUMENT, sharepointSiteListResult.getDisplayName())) {
                sharepointSiteListResult.setDisplayName("默认文档");
            }
            sites.add(sharepointSiteListResult);
        }
        sites.sort(Comparator.comparing(SharepointSiteListResult::getCreatedDateTime));
        return AjaxJson.getSuccessData(sites);
    }

    private RestClient createRestClient(Integer proxyId) {
        ProxyConfig proxyConfig = networkProxyService.resolveProxyConfig(proxyId);
        return RestClientSupport.createHandle(b -> b.proxyConfig(proxyConfig)).getRestClient();
    }

    /**
     * 携带 Bearer 令牌发送 Graph 请求并把响应体解析为 JSON 对象，状态码不是 200 时由 failure 生成业务异常。
     * 4xx/5xx 由 retrieve() 抛出 RestClientResponseException，转换时作为 cause 保留；其余非 200 状态没有 cause。
     *
     * @param   request
     *          已设置地址的请求
     *
     * @param   accessToken
     *          访问令牌
     *
     * @param   failure
     *          非 200 响应到业务异常的转换
     *
     * @return  响应体 JSON 对象
     */
    private static ObjectNode requestJson(RestClient.RequestHeadersSpec<?> request, String accessToken, RequestFailure failure) {
        ResponseEntity<String> responseEntity;
        try {
            responseEntity = request.header(HttpHeaders.AUTHORIZATION, getBearer(accessToken)).retrieve().toEntity(String.class);
        } catch (RestClientResponseException e) {
            throw failure.create(e.getStatusCode().value(), e.getResponseBodyAsString(), e);
        }
        if (responseEntity.getStatusCode().value() != HttpStatus.OK.value()) {
            throw failure.create(responseEntity.getStatusCode().value(), responseEntity.getBody(), null);
        }
        return JsonUtil.parseObjectNodeRequired(responseEntity.getBody());
    }

    @FunctionalInterface
    private interface RequestFailure {

        BizException create(int status, String responseBody, Throwable cause);

    }

    /**
     * 根据类型获取 API 地址
     *
     * @param   type
     *          网站类型：
     *              Standard：标准版
     *              China：世纪互联版
     *
     * @return  API 地址
     */
    private String getHostByType(String type) {
        if (Objects.equals(type, "Standard")) {
            return MicrosoftCloudEnum.GLOBAL.getGraphEndPoint();
        } else if (Objects.equals(type, "China")) {
            return MicrosoftCloudEnum.CHINA.getGraphEndPoint();
        } else {
            throw new BizException(ErrorCode.BIZ_UNSUPPORTED_STORAGE_TYPE);
        }
    }

    /**
     * 获取搜索网站请求 URL
     *
     * @param   type
     *          网站类型：
     *              Standard：标准版
     *              China：世纪互联版
     *
     * @return  搜索网站请求 URL
     */
    private String getSearchSiteUrlByType(String type) {
        String hostByType = getHostByType(type);
        return String.format("https://%s/v1.0/sites", hostByType);
    }

    /**
     * 获取指定网站下的文档库 (list) 列表请求 URL
     *
     * @param   type
     *          网站类型：
     *              Standard：标准版
     *              China：世纪互联版
     *
     * @param   siteId
     *          网站 ID
     *
     * @return  网站文档库列表请求 URL
     */
    private String getSiteListsUrlByType(String type, String siteId) {
        String hostByType = getHostByType(type);
        return String.format("https://%s/v1.0/sites/%s/lists?$select=id,displayName,createdDateTime,webUrl,list", hostByType, siteId);
    }

    /**
     * 获取 Bearer 格式的 Token
     *
     * @param   accessToken
     *          访问令牌
     *
     * @return  Bearer 格式的 Token
     */
    private static String getBearer(String accessToken) {
        return String.format("%s %s", "Bearer", accessToken);
    }

}