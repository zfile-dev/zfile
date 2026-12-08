package im.zhaojun.zfile.module.config.controller;

import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.FrontIndexHtmlCacheService;
import im.zhaojun.zfile.module.config.service.GuestHomepageService;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("前端首页控制器测试")
class FrontIndexControllerTest {

    @Test
    @DisplayName("首页要求浏览器每次重新校验")
    void redirect_requireCacheRevalidation() {
        SystemConfigDTO systemConfig = new SystemConfigDTO();
        SystemConfigService systemConfigService = mock(SystemConfigService.class);
        when(systemConfigService.getSystemConfig()).thenReturn(systemConfig);

        FrontIndexHtmlCacheService htmlCacheService = mock(FrontIndexHtmlCacheService.class);
        when(htmlCacheService.getIndexHtml(systemConfig))
                .thenReturn(FrontIndexHtmlCacheService.LoadResult.ok("<html></html>"));

        FrontIndexController controller = new FrontIndexController(systemConfigService, htmlCacheService,
                mock(GuestHomepageService.class));

        ResponseEntity<String> response = controller.redirect();

        assertEquals("no-cache, must-revalidate, proxy-revalidate",
                response.getHeaders().getFirst(HttpHeaders.CACHE_CONTROL));
        assertEquals("no-cache", response.getHeaders().getFirst(HttpHeaders.PRAGMA));
        assertEquals("<html></html>", response.getBody());
    }

}