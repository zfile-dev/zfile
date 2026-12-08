package im.zhaojun.zfile.module.storage.controller.helper;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import tools.jackson.databind.node.ObjectNode;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.storage.model.request.BaiduNetdiskDeviceTokenRequest;
import im.zhaojun.zfile.module.storage.model.result.BaiduNetdiskDeviceCodeResult;
import im.zhaojun.zfile.module.storage.model.result.BaiduNetdiskTokenStatusResult;
import im.zhaojun.zfile.module.storage.service.NetworkProxyService;
import im.zhaojun.zfile.module.storage.support.BaiduNetdiskApiSupport;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.client.RestClientResponseException;

import java.util.HashMap;
import java.util.Map;

/**
 * 百度网盘设备码授权接口。
 * 协议参考：https://pan.baidu.com/union/doc/fl1x114ti
 *
 * @author zhaojun
 */
@Tag(name = "百度网盘工具辅助模块")
@Controller
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin/tools/baidu-netdisk")
@Slf4j
@RequiredArgsConstructor
public class BaiduNetdiskHelperController {

    private static final String DEVICE_CODE_URL = "https://openapi.baidu.com/oauth/2.0/device/code";

    private static final String DEVICE_TOKEN_URL = "https://openapi.baidu.com/oauth/2.0/token";

    private final NetworkProxyService networkProxyService;

    @GetMapping("/deviceCode")
    @ResponseBody
    @ApiOperationSupport(order = 1)
    @Operation(summary = "获取设备码及授权二维码")
    public AjaxJson<BaiduNetdiskDeviceCodeResult> getDeviceCode(String appKey,
                                                               @RequestParam(required = false) Integer proxyId) {
        ProxyConfig proxyConfig = networkProxyService.resolveProxyConfig(proxyId);
        RestClientHandle restClientHandle = RestClientSupport.createHandle(b -> b.proxyConfig(proxyConfig));
        Map<String, Object> query = new HashMap<>();
        query.put("response_type", "device_code");
        query.put("client_id", appKey);
        query.put("scope", "basic,netdisk");
        String body = restClientHandle.getRestClient()
                .get()
                .uri(RestClientSupport.toUri(DEVICE_CODE_URL, query))
                .headers(headers -> headers.set(HttpHeaders.USER_AGENT, BaiduNetdiskApiSupport.USER_AGENT))
                .retrieve()
                .body(String.class);

        ObjectNode jsonObject = JsonUtil.parseObjectNodeRequired(body);
        if (!jsonObject.hasNonNull("device_code")) {
            throw new SystemException("获取百度网盘设备码失败, 响应摘要: " + LogSanitizer.summarize(body));
        }

        BaiduNetdiskDeviceCodeResult result = new BaiduNetdiskDeviceCodeResult();
        result.setDeviceCode(jsonObject.get("device_code").asText());
        result.setUserCode(jsonObject.path("user_code").asText(null));
        result.setVerificationUrl(jsonObject.path("verification_url").asText(null));
        result.setQrcodeUrl(jsonObject.path("qrcode_url").asText(null));
        result.setExpiresIn(jsonObject.path("expires_in").asInt(300));
        result.setInterval(jsonObject.path("interval").asInt(5));
        return AjaxJson.getSuccessData(result);
    }

    @PostMapping("/deviceCodeStatus")
    @ResponseBody
    @ApiOperationSupport(order = 2)
    @Operation(summary = "轮询设备码授权状态并换取令牌")
    @DemoDisable
    public AjaxJson<BaiduNetdiskTokenStatusResult> getDeviceCodeStatus(@Valid @RequestBody BaiduNetdiskDeviceTokenRequest request) {
        // 轮询间隔须大于响应中的 interval(默认 5 秒), 由前端控制节奏
        ProxyConfig proxyConfig = networkProxyService.resolveProxyConfig(request.getProxyId());
        RestClientHandle restClientHandle = RestClientSupport.createHandle(b -> b.proxyConfig(proxyConfig));
        Map<String, Object> query = new HashMap<>();
        query.put("grant_type", "device_token");
        query.put("code", request.getDeviceCode());
        query.put("client_id", request.getAppKey());
        query.put("client_secret", request.getSecretKey());

        String body;
        try {
            body = restClientHandle.getRestClient()
                    .get()
                    .uri(RestClientSupport.toUri(DEVICE_TOKEN_URL, query))
                    .headers(headers -> headers.set(HttpHeaders.USER_AGENT, BaiduNetdiskApiSupport.USER_AGENT))
                    .retrieve()
                    .body(String.class);
        } catch (RestClientResponseException e) {
            // 用户尚未完成授权时, 百度可能以非 2xx 状态码返回 OAuth 错误体, 不视为系统异常, 继续按错误体判定状态
            body = e.getResponseBodyAsString();
        }

        ObjectNode jsonObject;
        try {
            jsonObject = JsonUtil.parseObjectNode(body);
        } catch (RuntimeException e) {
            // 网关错误页等非 JSON 响应与空响应体同样视为授权响应解析失败, 不向前端抛出 500
            log.warn("百度网盘授权响应解析失败, 响应摘要: {}", LogSanitizer.summarize(body), e);
            jsonObject = null;
        }
        if (jsonObject == null) {
            return AjaxJson.getSuccessData(BaiduNetdiskTokenStatusResult.error("百度网盘授权响应解析失败"));
        }

        if (jsonObject.hasNonNull("access_token")) {
            String accessToken = jsonObject.get("access_token").asText();
            String refreshToken = jsonObject.path("refresh_token").asText(null);
            int expiresIn = jsonObject.path("expires_in").asInt(0);
            Integer expiredAt = expiresIn + (int) (System.currentTimeMillis() / 1000);
            return AjaxJson.getSuccessData(BaiduNetdiskTokenStatusResult.success(accessToken, refreshToken, expiredAt));
        }

        // pending 错误体形态官方无一手样例, 防御式处理: 仅设备码过期/失效按失败返回,
        // 其余(含 authorization_pending/slow_down 及未知错误)均视为等待中, 由前端按 expires_in 控制轮询超时
        String error = jsonObject.path("error").asText("");
        if ("expired_token".equals(error) || "invalid_grant".equals(error)) {
            return AjaxJson.getSuccessData(BaiduNetdiskTokenStatusResult.error("设备码已过期或失效, 请重新获取二维码"));
        }
        return AjaxJson.getSuccessData(BaiduNetdiskTokenStatusResult.waiting());
    }

}