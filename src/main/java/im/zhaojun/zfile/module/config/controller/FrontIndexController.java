package im.zhaojun.zfile.module.config.controller;

import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.model.enums.GuestHomepageModeEnum;
import im.zhaojun.zfile.module.config.service.FrontIndexHtmlCacheService;
import im.zhaojun.zfile.module.config.service.GuestHomepageService;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import io.swagger.v3.oas.annotations.Hidden;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * 处理前端首页 Controller
 *
 * @author zhaojun
 */
@Controller
@Hidden
@RequiredArgsConstructor
public class FrontIndexController {

    private static final String CONTENT_TYPE_TEXT_HTML_UTF8 = "text/html; charset=UTF-8";

    private final SystemConfigService systemConfigService;

    private final FrontIndexHtmlCacheService frontIndexHtmlCacheService;

    private final GuestHomepageService guestHomepageService;

    /**
     * 返回按系统配置替换标题和图标后的 index.html.
     *
     * @return  index.html 内容; 文件读取失败返回 500, 文件不存在返回 404
     */
    @RequestMapping(value = { "/"})
    @ResponseBody
    public ResponseEntity<String> redirect() {
        SystemConfigDTO systemConfig = systemConfigService.getSystemConfig();
        FrontIndexHtmlCacheService.LoadResult loadResult = frontIndexHtmlCacheService.getIndexHtml(systemConfig);

        if (loadResult.isOk()) {
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_TYPE, CONTENT_TYPE_TEXT_HTML_UTF8)
                    .header(HttpHeaders.CACHE_CONTROL, "no-cache, must-revalidate, proxy-revalidate")
                    .header(HttpHeaders.PRAGMA, "no-cache")
                    .body(loadResult.html());
        }

        if (loadResult.status() == FrontIndexHtmlCacheService.LoadResult.Status.READ_ERROR) {
            return ResponseEntity.status(500).body("static index.html read error");
        }

        return ResponseEntity.status(404).body("static index.html not found");
    }

    @RequestMapping(value = { "/guest"})
    @ResponseBody
    public ResponseEntity<String> guest() {
        SystemConfigDTO systemConfig = systemConfigService.getSystemConfig();
        GuestHomepageModeEnum guestHomepageMode = systemConfig.getGuestHomepageMode();
        if (guestHomepageMode == GuestHomepageModeEnum.DEFAULT) {
            return redirect();
        }
        if (guestHomepageMode == GuestHomepageModeEnum.REDIRECT_LOGIN) {
            return ResponseEntity.status(302)
                    .header(HttpHeaders.CACHE_CONTROL, "no-store")
                    .header(HttpHeaders.LOCATION, guestHomepageService.getGuestLoginRedirectUrl(systemConfig))
                    .build();
        }
        if (guestHomepageMode == GuestHomepageModeEnum.CUSTOM_TEXT) {
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_TYPE, CONTENT_TYPE_TEXT_HTML_UTF8)
                    .body(guestHomepageService.buildGuestCustomTextHtml(systemConfig));
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, CONTENT_TYPE_TEXT_HTML_UTF8)
                .body(systemConfig.getGuestIndexHtml());
    }

}