package im.zhaojun.zfile.module.storage.controller.helper;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.stp.StpUtil;
import tools.jackson.databind.node.ObjectNode;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.storage.model.dto.OAuth2TokenDTO;
import im.zhaojun.zfile.module.storage.model.request.OAuth2ExchangeRequest;
import im.zhaojun.zfile.module.storage.model.request.OAuth2AuthorizeRequest;
import im.zhaojun.zfile.module.storage.model.result.OAuth2AuthorizationResult;
import im.zhaojun.zfile.module.storage.oauth2.service.OAuth2AuthorizationSessionService;
import im.zhaojun.zfile.module.storage.model.result.OAuth2ExchangeResult;
import im.zhaojun.zfile.module.storage.oauth2.service.BaiduNetdiskOAuth2ServiceImpl;
import im.zhaojun.zfile.module.storage.oauth2.service.GoogleDriveOAuth2ServiceImpl;
import im.zhaojun.zfile.module.storage.oauth2.service.IOAuth2Service;
import im.zhaojun.zfile.module.storage.oauth2.service.OneDriveChinaOAuth2ServiceImpl;
import im.zhaojun.zfile.module.storage.oauth2.service.OneDriveOAuth2ServiceImpl;
import im.zhaojun.zfile.module.storage.service.NetworkProxyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * 在 ZFile 服务端用授权码交换存储源令牌。
 *
 * @author zhaojun
 */
@Tag(name = "OAuth2 令牌交换辅助模块")
@Controller
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin/tools/oauth2")
@Slf4j
@RequiredArgsConstructor
public class OAuth2ExchangeHelperController {

    private final OneDriveOAuth2ServiceImpl oneDriveOAuth2Service;

    private final OneDriveChinaOAuth2ServiceImpl oneDriveChinaOAuth2Service;

    private final GoogleDriveOAuth2ServiceImpl googleDriveOAuth2Service;

    private final BaiduNetdiskOAuth2ServiceImpl baiduNetdiskOAuth2Service;

    private final NetworkProxyService networkProxyService;

    private final OAuth2AuthorizationSessionService authorizationSessionService;

    @PostMapping("/authorize")
    @ResponseBody
    @DemoDisable
    @Operation(summary = "创建存储源授权会话")
    public AjaxJson<OAuth2AuthorizationResult> authorize(@Valid @RequestBody OAuth2AuthorizeRequest request) {
        return AjaxJson.getSuccessData(authorizationSessionService.create(request,
                StpUtil.getLoginIdAsString(), resolveOAuth2Service(request.getType())));
    }

    /**
     * 用授权回调地址中的 code 在本地换取 OAuth2 令牌，client 凭据和回调地址取自 {@link #authorize} 创建的授权会话.
     *
     * @param   request
     *          令牌交换请求, 含存储源类型、授权回调完整地址和授权会话标识
     * @return  换取到的访问令牌与刷新令牌
     */
    @PostMapping("/exchange")
    @ResponseBody
    @ApiOperationSupport(order = 1)
    @Operation(summary = "本地换取 OAuth2 令牌",
            description = "从授权后浏览器地址栏的完整回调地址中解析 code, 在本服务端换取令牌, 不依赖第三方回调服务器.")
    @DemoDisable
    public AjaxJson<OAuth2ExchangeResult> exchange(@Valid @RequestBody OAuth2ExchangeRequest request) {
        IOAuth2Service oAuth2Service = resolveOAuth2Service(request.getType());
        ProxyConfig proxyConfig = networkProxyService.resolveProxyConfig(request.getProxyId());
        var authorization = authorizationSessionService.consume(request.getState(), request.getType(),
                StpUtil.getLoginIdAsString(), request.getCallbackUrl());
        OAuth2TokenDTO token = oAuth2Service.getTokenByCode(authorization.code(), authorization.clientId(),
                authorization.clientSecret(), authorization.redirectUri(), proxyConfig);

        if (!token.isSuccess()) {
            String errorSummary = summarizeTokenError(token.getBody());
            log.warn("OAuth2 本地换取令牌失败, type: {}, redirectUri: {}, 错误摘要: {}",
                    request.getType(), authorization.redirectUri(), errorSummary);
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "获取令牌失败: " + errorSummary);
        }

        if (StringUtils.isEmpty(token.getAccessToken()) || StringUtils.isEmpty(token.getRefreshToken())) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "授权结果缺少访问令牌或刷新令牌，请重新授权并同意离线访问");
        }
        log.info("OAuth2 本地换取令牌成功, type: {}, redirectUri: {}", request.getType(), authorization.redirectUri());
        return AjaxJson.getSuccessData(
                new OAuth2ExchangeResult(token.getAccessToken(), token.getRefreshToken(), token.getExpiredAt()));
    }

    /**
     * 根据存储源类型路由到对应的 OAuth2 服务.
     *
     * @param   type
     *          存储源类型(onedrive / onedrive-china / sharepoint / sharepoint-china / google-drive / baidu-netdisk)
     * @return  对应的 OAuth2 服务
     */
    private IOAuth2Service resolveOAuth2Service(String type) {
        return switch (type) {
            case "onedrive", "sharepoint" -> oneDriveOAuth2Service;
            case "onedrive-china", "sharepoint-china" -> oneDriveChinaOAuth2Service;
            case "google-drive" -> googleDriveOAuth2Service;
            case "baidu-netdisk" -> baiduNetdiskOAuth2Service;
            default -> throw new BizException(ErrorCode.BIZ_OAUTH2_PROVIDER_UNSUPPORTED);
        };
    }

    /**
     * 提取令牌交换失败响应中的关键错误信息, 避免向前端/日志输出完整响应体.
     *
     * @param   body
     *          OAuth2 令牌端点返回的原始响应体
     * @return  错误摘要(error 与 error_description)
     */
    private String summarizeTokenError(String body) {
        if (StringUtils.isEmpty(body)) {
            return "未知错误";
        }
        try {
            ObjectNode json = JsonUtil.parseObjectNodeRequired(body);
            String error = json.has("error") ? json.get("error").asText() : "";
            String description = json.has("error_description") ? json.get("error_description").asText() : "";
            String summary = (error + " " + description).trim();
            if (StringUtils.isEmpty(summary)) {
                return "未知错误";
            }
            return summary.length() > 300 ? summary.substring(0, 300) : summary;
        } catch (Exception e) {
            return body.length() > 200 ? body.substring(0, 200) : body;
        }
    }

}