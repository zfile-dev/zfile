package im.zhaojun.zfile.module.storage.controller.helper;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.module.storage.model.request.GetGoogleDriveListRequest;
import im.zhaojun.zfile.module.storage.model.result.GoogleDriveInfoResult;
import im.zhaojun.zfile.module.storage.service.NetworkProxyService;
import im.zhaojun.zfile.core.util.AjaxJson;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;

import jakarta.validation.Valid;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * @author zhaojun
 */
@Tag(name = "gd 工具辅助模块")
@Controller
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin/tools/gd")
@RequiredArgsConstructor
public class GoogleDriveHelperController {

    /**
     * drives.list 的 pageSize 上限为 100，默认仅 10 条，超出时以 nextPageToken 续页。
     */
    private static final int DRIVES_PAGE_SIZE = 100;

    /**
     * 续页次数上限，避免服务端持续返回新的 nextPageToken 时无限请求。
     */
    private static final int MAX_DRIVE_PAGES = 100;

    private final NetworkProxyService networkProxyService;

    @PostMapping("/drives")
    @ResponseBody
    @ApiOperationSupport(order = 1)
    @Operation(summary = "获取 gd drives 列表")
    public AjaxJson<List<GoogleDriveInfoResult>> getDrives(@Valid @RequestBody GetGoogleDriveListRequest googleDriveListRequest) {
        List<GoogleDriveInfoResult> bucketNameList = new ArrayList<>();
        String accessToken = googleDriveListRequest.getAccessToken();

        ProxyConfig proxyConfig = networkProxyService.resolveProxyConfig(googleDriveListRequest.getProxyId());
        RestClientHandle restClientHandle = RestClientSupport.createHandle(b -> b.proxyConfig(proxyConfig));
        String pageToken = null;
        Set<String> seenPageTokens = new HashSet<>();
        for (int page = 0; page < MAX_DRIVE_PAGES; page++) {
            Map<String, Object> queryParams = new LinkedHashMap<>();
            queryParams.put("pageSize", DRIVES_PAGE_SIZE);
            if (pageToken != null) {
                queryParams.put("pageToken", pageToken);
            }
            ResponseEntity<String> responseEntity = restClientHandle.getRestClient()
                    .get()
                    .uri(RestClientSupport.toUri("https://www.googleapis.com/drive/v3/drives", queryParams))
                    .headers(headers -> headers.setBearerAuth(accessToken))
                    .retrieve()
                    .toEntity(String.class);
            String body = responseEntity.getBody();
            ObjectNode jsonObject = JsonUtil.parseObjectNodeRequired(body);
            ArrayNode drives = (ArrayNode) jsonObject.get("drives");

            for (int i = 0; i < drives.size(); i++) {
                JsonNode drive = drives.get(i);
                String id = drive.get("id").asText();
                String name = drive.get("name").asText();
                bucketNameList.add(new GoogleDriveInfoResult(id, name));
            }

            JsonNode nextPageToken = jsonObject.get("nextPageToken");
            if (nextPageToken == null || nextPageToken.isNull() || nextPageToken.asText().isEmpty()) {
                return AjaxJson.getSuccessData(bucketNameList);
            }
            pageToken = nextPageToken.asText();
            if (!seenPageTokens.add(pageToken)) {
                throw new SystemException("Google Drive drives.list 返回了重复的 nextPageToken: " + pageToken);
            }
        }

        throw new SystemException("Google Drive drives.list 超过 " + MAX_DRIVE_PAGES + " 页仍未结束");
    }

}