package im.zhaojun.zfile.module.config.service;

import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.monitor.model.result.BuildInfoResult;
import im.zhaojun.zfile.module.monitor.service.BuildInfoProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.autoconfigure.web.WebProperties;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("前端首页缓存服务测试")
class FrontIndexHtmlCacheServiceTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("首页注入运行中的 ZFile 版本号")
    void getIndexHtml_injectZFileVersion() throws Exception {
        String expectedVersion = "5.0.2";
        Path indexHtml = tempDir.resolve("index.html");
        Files.writeString(indexHtml,
                "<html><head><title>ZFile</title><link rel=\"icon\" href=\"/favicon.svg\"></head></html>");

        WebProperties webProperties = new WebProperties();
        webProperties.getResources().setStaticLocations(new String[]{"file:" + tempDir + "/"});

        BuildInfoResult buildInfo = new BuildInfoResult();
        buildInfo.setVersion(expectedVersion);
        BuildInfoProvider buildInfoProvider = mock(BuildInfoProvider.class);
        when(buildInfoProvider.get()).thenReturn(buildInfo);

        FrontIndexHtmlCacheService service = new FrontIndexHtmlCacheService(webProperties, buildInfoProvider);

        SystemConfigDTO systemConfig = new SystemConfigDTO();
        systemConfig.setSiteName("测试站点");
        systemConfig.setFaviconUrl("/custom.svg");
        systemConfig.setDirectLinkPrefix("Direct-Link");

        FrontIndexHtmlCacheService.LoadResult result = service.getIndexHtml(systemConfig);

        assertTrue(result.isOk());
        assertTrue(result.html().contains("window.__ZFILE_VERSION__ = \"" + expectedVersion + "\""));
        assertTrue(result.html().contains("window.__ZFILE_DIRECT_LINK_PREFIX__ = \"direct-link\""));
        assertTrue(result.html().contains("<title>测试站点</title>"));
        assertTrue(result.html().contains("/custom.svg"));
        assertFalse(result.html().contains("/favicon.svg"));
    }

}