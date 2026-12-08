package im.zhaojun.zfile.module.storage.controller.callback;

import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import im.zhaojun.zfile.module.storage.oauth2.service.IOAuth2Service;
import im.zhaojun.zfile.module.storage.oauth2.util.OAuth2CallbackHtmlRenderer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * 百度网盘 OAuth2 授权码模式回调模块
 *
 * @author zhaojun
 */
@Tag(name = "百度网盘认证回调模块")
@Controller
@RequestMapping(value = {"/baidu-netdisk"})
public class BaiduNetdiskCallbackController {

    @Resource
    private IOAuth2Service baiduNetdiskOAuth2ServiceImpl;

    @GetMapping("/authorize")
    @ApiOperationSupport(order = 1)
    @Operation(summary = "生成 OAuth2 登录 URL", description = "生成百度网盘 OAuth2 授权码模式登录 URL.")
    public String authorize(String clientId, String clientSecret, String redirectUri) {
        String authorizeUrl = baiduNetdiskOAuth2ServiceImpl.generateAuthorizationUrl(clientId, clientSecret, redirectUri);
        return "redirect:" + authorizeUrl;
    }

    @GetMapping(value = "/callback")
    public ResponseEntity<String> baiduNetdiskCallback(String code, String state) {
        return OAuth2CallbackHtmlRenderer.renderResponse("百度网盘", baiduNetdiskOAuth2ServiceImpl.getTokenByCallback(code, state));
    }

}