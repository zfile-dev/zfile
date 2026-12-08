package im.zhaojun.zfile.module.storage.controller.callback;

import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import im.zhaojun.zfile.module.storage.oauth2.service.OneDriveChinaOAuth2ServiceImpl;
import im.zhaojun.zfile.module.storage.oauth2.service.OneDriveOAuth2ServiceImpl;
import im.zhaojun.zfile.module.storage.oauth2.util.OAuth2CallbackHtmlRenderer;
import im.zhaojun.zfile.module.storage.oauth2.service.OAuth2AuthorizationSessionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * OneDrive 授权回调
 *
 * @author zhaojun
 */
@Tag(name = "OneDrive 认证回调模块")
@Controller
@RequestMapping(value = {"/onedrive", "/onedirve"})
@RequiredArgsConstructor
public class OneDriveCallbackController {

    private final OneDriveOAuth2ServiceImpl oneDriveOAuth2Service;

    private final OneDriveChinaOAuth2ServiceImpl oneDriveChinaOAuth2Service;

    @GetMapping("/authorize")
    @ApiOperationSupport(order = 1)
    @Operation(summary = "生成 OAuth2 登录 URL", description = "生成 OneDrive OAuth2 登录 URL，用于国际版、家庭版等非世纪互联运营的 OneDrive.")
    public String authorize(String clientId, String clientSecret, String redirectUri) {
        String authorizeUrl = oneDriveOAuth2Service.generateAuthorizationUrl(clientId, clientSecret, redirectUri);
        return "redirect:" + authorizeUrl;
    }


    @GetMapping(value = "/callback")
    @ApiOperationSupport(order = 2)
    @Operation(summary = "OAuth2 回调地址", description = "根据 OAuth2 协议，登录成功后，会返回给网站一个 code，用此 code 去换取 accessToken 和 refreshToken.（oneDrive 会回调此接口）")
    public ResponseEntity<String> oneDriveCallback(String code, String state) {
        if (OAuth2AuthorizationSessionService.isPasteState(state)) {
            return OAuth2CallbackHtmlRenderer.renderPasteResponse();
        }
        return OAuth2CallbackHtmlRenderer.renderResponse("OneDrive 国际版", oneDriveOAuth2Service.getTokenByCallback(code, state));
    }


    @GetMapping("/china-authorize")
    @ApiOperationSupport(order = 3)
    @Operation(summary = "生成 OAuth2 登录 URL(世纪互联)", description = "生成 OneDrive OAuth2 登录 URL，用于世纪互联版本.")
    public String authorizeChina(String clientId, String clientSecret, String redirectUri) {
        String authorizeUrl = oneDriveChinaOAuth2Service.generateAuthorizationUrl(clientId, clientSecret, redirectUri);
        return "redirect:" + authorizeUrl;
    }


    @GetMapping(value = "/china-callback")
    @ApiOperationSupport(order = 4)
    @Operation(summary = "OAuth2 回调地址(世纪互联)", description = "根据 OAuth2 协议，登录成功后，会返回给网站一个 code，用此 code 去换取 accessToken 和 refreshToken.（oneDrive 会回调此接口）")
    public ResponseEntity<String> oneDriveChinaCallback(String code, String state) {
        if (OAuth2AuthorizationSessionService.isPasteState(state)) {
            return OAuth2CallbackHtmlRenderer.renderPasteResponse();
        }
        return OAuth2CallbackHtmlRenderer.renderResponse("OneDrive 世纪互联", oneDriveChinaOAuth2Service.getTokenByCallback(code, state));
    }

}