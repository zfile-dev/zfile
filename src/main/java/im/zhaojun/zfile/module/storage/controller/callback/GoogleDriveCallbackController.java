package im.zhaojun.zfile.module.storage.controller.callback;

import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import im.zhaojun.zfile.module.storage.oauth2.service.IOAuth2Service;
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
 * @author zhaojun
 */
@Tag(name = "Google Drive 认证回调模块")
@Controller
@RequestMapping(value = {"/gd"})
@RequiredArgsConstructor
public class GoogleDriveCallbackController {

    private final IOAuth2Service googleDriveOAuth2ServiceImpl;

    @GetMapping("/authorize")
    @ApiOperationSupport(order = 1)
    @Operation(summary = "生成 OAuth2 登录 URL", description = "生成 Google Drive OAuth2 登录 URL.")
    public String authorize(String clientId, String clientSecret, String redirectUri) {
        String authorizeUrl = googleDriveOAuth2ServiceImpl.generateAuthorizationUrl(clientId, clientSecret, redirectUri);
        return "redirect:" + authorizeUrl;
    }

    @GetMapping(value = "/callback")
    public ResponseEntity<String> googleDriveCallback(String code, String state) {
        if (OAuth2AuthorizationSessionService.isPasteState(state)) {
            return OAuth2CallbackHtmlRenderer.renderPasteResponse();
        }
        return OAuth2CallbackHtmlRenderer.renderResponse("Google Drive", googleDriveOAuth2ServiceImpl.getTokenByCallback(code, state));
    }

}