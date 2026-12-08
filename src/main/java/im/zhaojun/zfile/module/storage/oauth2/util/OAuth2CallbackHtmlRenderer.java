package im.zhaojun.zfile.module.storage.oauth2.util;

import im.zhaojun.zfile.core.util.HtmlTemplateUtils;
import im.zhaojun.zfile.module.storage.model.dto.OAuth2TokenDTO;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/**
 * 生成 OAuth2 授权回调结果页。
 *
 * @author zhaojun
 */
public class OAuth2CallbackHtmlRenderer {

    private static final String TEMPLATE_PATH = "templates/oauth2-callback.html";

    /**
     * 缓存的模板内容，启动时加载一次
     */
    private static final String TEMPLATE = HtmlTemplateUtils.loadTemplate(TEMPLATE_PATH);

    private static final String PASTE_TEMPLATE = HtmlTemplateUtils.loadTemplate("templates/oauth2-paste-callback.html");

    public static ResponseEntity<String> renderPasteResponse() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header("Referrer-Policy", "no-referrer")
                .contentType(MediaType.TEXT_HTML).body(PASTE_TEMPLATE);
    }

    private OAuth2CallbackHtmlRenderer() {
    }

    /**
     * 生成 OAuth2 回调结果页响应；页面包含令牌，响应禁止缓存。
     *
     * @param   type
     *          令牌类型（如 "OneDrive 国际版"、"Google Drive" 等）
     * @param   token
     *          OAuth2 令牌信息
     * @return  HTML 页面响应
     */
    public static ResponseEntity<String> renderResponse(String type, OAuth2TokenDTO token) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.TEXT_HTML)
                .body(render(type, token));
    }

    private static String render(String type, OAuth2TokenDTO token) {
        String title = type != null ? type + "令牌获取结果" : "ZFile OneDrive / SharePoint 令牌获取结果";
        String statusHtml = token.isSuccess()
                ? "<span class=\"text-success\">获取成功</span>"
                : "<span class=\"text-error\">获取失败</span>";

        return HtmlTemplateUtils.render(TEMPLATE, HtmlTemplateUtils.variables()
                .putEscaped("title", title)
                .putRaw("statusHtml", statusHtml)
                .putEscaped("accessToken", token.getAccessToken())
                .putEscaped("refreshToken", token.getRefreshToken())
                .putEscaped("expiresAt", token.getExpiredAt() == null ? "" : token.getExpiredAt().toString())
                .putEscaped("clientId", token.getClientId())
                .putEscaped("clientSecret", token.getClientSecret())
                .putEscaped("redirectUri", token.getRedirectUri())
                .putEscaped("body", token.getBody())
                .build());
    }

}