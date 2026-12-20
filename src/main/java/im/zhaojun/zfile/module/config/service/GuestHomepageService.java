package im.zhaojun.zfile.module.config.service;

import im.zhaojun.zfile.core.util.HtmlTemplateUtils;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.user.util.LoginEntryPathUtils;
import org.springframework.stereotype.Service;

/**
 * 访客首页策略服务。
 *
 * @author zhaojun
 */
@Service
public class GuestHomepageService {

    private static final String TEMPLATE_PATH = "templates/guest-homepage-custom-text.html";

    private static final String LOGIN_ACTION_TEMPLATE = """
            <div class="actions">
                <a class="btn" href="{{loginUrl}}">前往登录</a>
            </div>
            """;

    private static final String CUSTOM_TEXT_TEMPLATE = HtmlTemplateUtils.loadTemplate(TEMPLATE_PATH);

    /**
     * 获取访客首页跳转登录地址。
     *
     * @param   systemConfigDTO
     *          系统配置
     * @return  登录地址
     */
    public String getGuestLoginRedirectUrl(SystemConfigDTO systemConfigDTO) {
        return SystemConfigService.frontPageUrl(systemConfigDTO,
                LoginEntryPathUtils.resolveLoginPath(systemConfigDTO.getSecureLoginEntry()));
    }

    /**
     * 构建访客首页自定义文本页 HTML。
     *
     * @param   systemConfigDTO
     *          系统配置
     * @return  HTML 内容
     */
    public String buildGuestCustomTextHtml(SystemConfigDTO systemConfigDTO) {
        String loginActionHtml = "";
        if (Boolean.TRUE.equals(systemConfigDTO.getGuestHomepageShowLoginButton())) {
            loginActionHtml = HtmlTemplateUtils.render(LOGIN_ACTION_TEMPLATE, HtmlTemplateUtils.variables()
                    .putEscaped("loginUrl", getGuestLoginRedirectUrl(systemConfigDTO))
                    .build());
        }

        return HtmlTemplateUtils.render(CUSTOM_TEXT_TEMPLATE, HtmlTemplateUtils.variables()
                .putEscaped("title", systemConfigDTO.getGuestHomepageTitle())
                .putEscaped("message", systemConfigDTO.getGuestHomepageMessage())
                .putRaw("loginAction", loginActionHtml)
                .build());
    }

}