package im.zhaojun.zfile.module.config.controller;

import im.zhaojun.zfile.core.config.ZFileProperties;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.config.convert.SystemConfigConvert;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.model.enums.GuestHomepageModeEnum;
import im.zhaojun.zfile.module.config.model.result.FrontSiteConfigResult;
import im.zhaojun.zfile.module.config.service.DefaultSiteConfigCustomizer;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.user.context.UserExecutionContext;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mapstruct.factory.Mappers;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 站点基础控制器测试。
 *
 * @author zhaojun
 */
@DisplayName("站点基础控制器测试")
class SiteControllerTest {

    private SiteController controller;

    private SystemConfigService systemConfigService;

    @BeforeEach
    void setUp() {
        systemConfigService = mock(SystemConfigService.class);
        controller = new SiteController(new ZFileProperties(), mock(StorageSourceService.class), systemConfigService,
                Mappers.getMapper(SystemConfigConvert.class), new DefaultSiteConfigCustomizer());
    }

    @ParameterizedTest
    @CsvSource({
            "CUSTOM_TEXT, true, true",
            "DEFAULT, true, false",
            "CUSTOM_TEXT, false, false"
    })
    @DisplayName("仅匿名用户且访客首页已启用时返回游客标记")
    void globalConfig_shouldMarkGuestOnlyForAnonymousWithGuestHomepage(GuestHomepageModeEnum mode, boolean anonymous,
                                                                       boolean expectedGuest) {
        SystemConfigDTO config = new SystemConfigDTO();
        config.setGuestHomepageMode(mode);
        when(systemConfigService.getSystemConfig()).thenReturn(config);

        AjaxJson<FrontSiteConfigResult> response = UserExecutionContext.runAs(
                anonymous ? UserConstant.ANONYMOUS_ID : 100, controller::globalConfig);

        assertEquals(expectedGuest, response.getData().isGuest());
        assertEquals(5, response.getData().getLicenseMaxUsers());
        assertEquals(8, response.getData().getLicenseMaxStorages());
    }

    @Nested
    @DisplayName("自定义页面代码下发")
    class CustomCodeTest {

        @Test
        @DisplayName("匿名站点配置应返回登录页代码且不暴露后台代码")
        void globalConfig_anonymous_shouldExposeLoginCodeOnly() {
            SystemConfigDTO config = new SystemConfigDTO();
            config.setLoginCustomCss(".zf-auth-login { color: blue; }");
            config.setLoginCustomJs("window.loginReady = true;");
            config.setAdminCustomCss(".zf-admin-layout { color: green; }");
            config.setAdminCustomJs("window.adminReady = true;");
            when(systemConfigService.getSystemConfig()).thenReturn(config);

            FrontSiteConfigResult result = UserExecutionContext.runAs(
                    UserConstant.ANONYMOUS_ID, controller::globalConfig).getData();
            JsonNode json = JsonMapper.builderWithJackson2Defaults().build().valueToTree(result);

            assertEquals(config.getLoginCustomCss(), json.get("loginCustomCss").asText());
            assertEquals(config.getLoginCustomJs(), json.get("loginCustomJs").asText());
            assertFalse(json.has("adminCustomCss"));
            assertFalse(json.has("adminCustomJs"));
        }

    }

}