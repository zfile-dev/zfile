package im.zhaojun.zfile.module.storage.controller.helper;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import cn.hutool.core.codec.Base64;
import cn.hutool.core.util.RandomUtil;
import cn.hutool.crypto.SecureUtil;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.storage.model.result.Open115AuthDeviceCodeResult;
import im.zhaojun.zfile.module.storage.model.result.Open115GetStatusResult;
import im.zhaojun.zfile.module.storage.service.NetworkProxyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

@Tag(name = "115 工具辅助模块")
@Controller
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin/tools/115")
@RequiredArgsConstructor
public class Open115HelperController {

    private final NetworkProxyService networkProxyService;

    @GetMapping("/qrcode")
    @ResponseBody
    @ApiOperationSupport(order = 1)
    @Operation(summary = "获取二维码")
    public AjaxJson<Open115AuthDeviceCodeResult> generateQrCode(String appId,
                                                                @RequestParam(required = false) Integer proxyId) {
        String codeVerifier = RandomUtil.randomString(128);
        String codeChallenge = Base64.encode(SecureUtil.md5().digest(codeVerifier));

        // https://www.yuque.com/115yun/open/shtpzfhewv5nag11
        ProxyConfig proxyConfig = networkProxyService.resolveProxyConfig(proxyId);
        RestClientHandle restClientHandle = RestClientSupport.createHandle(b -> b.proxyConfig(proxyConfig));
        Map<String, Object> form = new HashMap<>();
        form.put("client_id", appId);
        form.put("code_challenge", codeChallenge);
        form.put("code_challenge_method", "md5");
        String body = restClientHandle.getRestClient()
                .post()
                .uri("https://passportapi.115.com/open/authDeviceCode")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(RestClientSupport.toFormData(form))
                .retrieve()
                .body(String.class);

        ObjectNode jsonObject = JsonUtil.parseObjectNodeRequired(body);
        if (jsonObject.get("state").asInt() == 0) {
            throw new SystemException(jsonObject.get("error").asText());
        }

        Open115AuthDeviceCodeResult open115AuthDeviceCodeResult = JsonUtil.treeToValue(jsonObject.get("data"), Open115AuthDeviceCodeResult.class);
        open115AuthDeviceCodeResult.setCodeVerifier(codeVerifier);
        return AjaxJson.getSuccessData(open115AuthDeviceCodeResult);
    }

    @PostMapping("/qrCodeStatus")
    @ResponseBody
    @ApiOperationSupport(order = 2)
    @Operation(summary = "获取二维码状态")
    @DemoDisable
    public AjaxJson<Open115GetStatusResult> getQrCodeStatus(@RequestBody Open115AuthDeviceCodeResult open115AuthDeviceCodeResult) {
        // 扫码授权全程(轮询状态 + 换取令牌)统一经选定的网络出站代理出站
        ProxyConfig proxyConfig = networkProxyService.resolveProxyConfig(open115AuthDeviceCodeResult.getProxyId());

        // https://www.yuque.com/115yun/open/shtpzfhewv5nag11#6d33298a
        RestClientHandle restClientHandle = RestClientSupport.createHandle(builder -> builder.readTimeout(Duration.ZERO).proxyConfig(proxyConfig));
        Map<String, Object> queryParams = new HashMap<>();
        queryParams.put("uid", open115AuthDeviceCodeResult.getUid());
        queryParams.put("time", open115AuthDeviceCodeResult.getTime());
        queryParams.put("sign", open115AuthDeviceCodeResult.getSign());
        String body = restClientHandle.getRestClient()
                .get()
                .uri(RestClientSupport.toUri("https://qrcodeapi.115.com/get/status/", queryParams))
                .retrieve()
                .body(String.class);

        ObjectNode jsonObject = JsonUtil.parseObjectNodeRequired(body);
        if (jsonObject.get("state").asInt() == 0) {
            return AjaxJson.getSuccessData(Open115GetStatusResult.error(jsonObject.get("error").asText()));
        }

        JsonNode dataNode = jsonObject.get("data");
        if (jsonObject.get("state").asInt() == 1 && !dataNode.has("status")) {
            return AjaxJson.getSuccessData(Open115GetStatusResult.waiting());
        }

        if (jsonObject.get("state").asInt() == 1 && dataNode.get("status").asInt() == 1) {
            return AjaxJson.getSuccessData(Open115GetStatusResult.scanning(dataNode.get("msg").asText()));
        }


        // https://www.yuque.com/115yun/open/shtpzfhewv5nag11#QCCVQ
        RestClientHandle tokenRestClientHandle = RestClientSupport.createHandle(b -> b.proxyConfig(proxyConfig));
        Map<String, Object> tokenForm = new HashMap<>();
        tokenForm.put("uid", open115AuthDeviceCodeResult.getUid());
        tokenForm.put("code_verifier", open115AuthDeviceCodeResult.getCodeVerifier());
        String deviceCodeToTokenBody = tokenRestClientHandle.getRestClient()
                .post()
                .uri("https://passportapi.115.com/open/deviceCodeToToken")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(RestClientSupport.toFormData(tokenForm))
                .retrieve()
                .body(String.class);
        ObjectNode tokenJsonObject = JsonUtil.parseObjectNodeRequired(deviceCodeToTokenBody);
        if (tokenJsonObject.get("state").asInt() == 0) {
            throw new SystemException(tokenJsonObject.get("error").asText());
        }
        JsonNode deviceCodeToTokenJsonObject = tokenJsonObject.get("data");
        String accessToken = deviceCodeToTokenJsonObject.get("access_token").asText();
        String refreshToken = deviceCodeToTokenJsonObject.get("refresh_token").asText();
        Integer expiresIn = deviceCodeToTokenJsonObject.get("expires_in").asInt();

        Integer expiredAt = expiresIn + (int) (System.currentTimeMillis() / 1000);

        return AjaxJson.getSuccessData(Open115GetStatusResult.success(accessToken, refreshToken, expiredAt));
    }

}