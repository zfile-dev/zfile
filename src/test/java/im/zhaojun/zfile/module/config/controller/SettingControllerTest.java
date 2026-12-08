package im.zhaojun.zfile.module.config.controller;

import tools.jackson.databind.json.JsonMapper;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.config.convert.SystemConfigConvert;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.model.enums.RootViewModeEnum;
import im.zhaojun.zfile.module.config.model.request.PatchViewConfigRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateLinkSettingRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateSecuritySettingRequest;
import im.zhaojun.zfile.module.config.model.result.SecurityConfigResult;
import im.zhaojun.zfile.module.config.model.result.SessionConfigResult;
import im.zhaojun.zfile.module.config.model.result.SiteConfigResult;
import im.zhaojun.zfile.module.config.model.result.UploadConfigResult;
import im.zhaojun.zfile.module.config.service.AdminConfigValidationService;
import im.zhaojun.zfile.module.config.service.DefaultSiteConfigCustomizer;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 站点设置控制器测试
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("站点设置控制器测试")
class SettingControllerTest {

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private AdminConfigValidationService adminConfigValidationService;

    private SettingController controller;

    @BeforeEach
    void setUp() {
        controller = new SettingController(systemConfigService, Mappers.getMapper(SystemConfigConvert.class),
                adminConfigValidationService, new DefaultSiteConfigCustomizer(), new MockHttpServletRequest());
    }

    @Nested
    @DisplayName("获取配置")
    class GetConfigTest {

        @Test
        @DisplayName("站点设置接口不应序列化授权码")
        void getSiteConfig_shouldNotExposeAuthCode() throws Exception {
            SystemConfigDTO systemConfigDTO = new SystemConfigDTO();
            systemConfigDTO.setSiteName("ZFile");
            when(systemConfigService.getSystemConfig()).thenReturn(systemConfigDTO);

            AjaxJson<SiteConfigResult> result = controller.getSiteConfig();

            assertEquals("ZFile", result.getData().getSiteName());
            assertFalse(JsonMapper.builderWithJackson2Defaults().build().writeValueAsString(result.getData()).contains("secret-auth-code"));
        }

        @Test
        @DisplayName("登录与认证接口应返回 Turnstile configured 标记")
        void getSecurityConfig_shouldReturnTurnstileConfiguredFlag() {
            SystemConfigDTO systemConfigDTO = new SystemConfigDTO();
            systemConfigDTO.setLoginTurnstileSecretKey("turnstile-secret");

            when(systemConfigService.getSystemConfig()).thenReturn(systemConfigDTO);

            AjaxJson<SecurityConfigResult> result = controller.getSecurityConfig();

            assertTrue(result.getData().getLoginTurnstileSecretConfigured());
        }

        @Test
        @DisplayName("上传设置接口未配置 tus 路径时返回空值，不替换为当前进程的默认目录")
        void getUploadConfig_blankTusStoragePath_shouldStayBlank() {
            SystemConfigDTO systemConfigDTO = new SystemConfigDTO();
            systemConfigDTO.setTusStoragePath("");

            when(systemConfigService.getSystemConfig()).thenReturn(systemConfigDTO);

            AjaxJson<UploadConfigResult> result = controller.getUploadConfig();

            assertEquals("", result.getData().getTusStoragePath());
        }

        @Test
        @DisplayName("会话设置接口返回有效期选项和默认有效期")
        void getSessionConfig_shouldReturnExpireOptionsAndDefault() {
            SystemConfigDTO systemConfigDTO = new SystemConfigDTO();
            systemConfigDTO.setSessionExpireOptions(List.of(0, 60, 1440));
            systemConfigDTO.setSessionExpireDefault(1440);

            when(systemConfigService.getSystemConfig()).thenReturn(systemConfigDTO);

            AjaxJson<SessionConfigResult> result = controller.getSessionConfig();

            assertEquals(List.of(0, 60, 1440), result.getData().getSessionExpireOptions());
            assertEquals(1440, result.getData().getSessionExpireDefault());
        }

    }

    @Nested
    @DisplayName("修改直链设置")
    class UpdateLinkSettingTest {

        @ParameterizedTest
        @NullSource
        @ValueSource(booleans = {true, false})
        @DisplayName("直链配置接口正确映射可执行内容开关且保留局部更新语义")
        void updateLinkSetting_activeContentPreview_shouldMapRequestAndResponse(Boolean allowed) {
            UpdateLinkSettingRequest request = new UpdateLinkSettingRequest();
            request.setAllowActiveContentPreview(allowed);

            controller.updateLinkSetting(request);

            ArgumentCaptor<SystemConfigDTO> captor = ArgumentCaptor.forClass(SystemConfigDTO.class);
            verify(systemConfigService).updateSystemConfig(captor.capture());
            assertEquals(allowed, captor.getValue().getAllowActiveContentPreview());
            assertNull(captor.getValue().getSiteName());
            when(systemConfigService.getSystemConfig()).thenReturn(captor.getValue());
            assertEquals(allowed, controller.getLinkConfig().getData().getAllowActiveContentPreview());
        }

    }

    @Nested
    @DisplayName("修改安全设置")
    class UpdateSecuritySettingTest {

        @Test
        @DisplayName("应使用当前配置验证 Turnstile，应用敏感字段并保存")
        void updateSecuritySetting_shouldVerifyApplySensitiveFieldsAndSave() {
            UpdateSecuritySettingRequest request = new UpdateSecuritySettingRequest();
            request.setLoginTurnstileSecretKey("new-secret");
            SystemConfigDTO currentConfig = new SystemConfigDTO();
            when(systemConfigService.getSystemConfig()).thenReturn(currentConfig);

            controller.updateSecuritySetting(request);

            ArgumentCaptor<SystemConfigDTO> captor = ArgumentCaptor.forClass(SystemConfigDTO.class);
            verify(systemConfigService).updateSystemConfig(captor.capture());
            verify(adminConfigValidationService).verifyLoginTurnstileConfigIfRequired(
                    request,
                    currentConfig,
                    "127.0.0.1"
            );
            verify(adminConfigValidationService).applySecuritySensitiveFields(request, captor.getValue());
        }

        @Test
        @DisplayName("Turnstile 验证失败时不应落库")
        void updateSecuritySetting_turnstileVerifyFailed_shouldNotSave() {
            UpdateSecuritySettingRequest request = new UpdateSecuritySettingRequest();
            SystemConfigDTO currentConfig = new SystemConfigDTO();
            when(systemConfigService.getSystemConfig()).thenReturn(currentConfig);
            doThrow(new BizException(ErrorCode.BIZ_LOGIN_TURNSTILE_CONFIG_VERIFY_FAILED, "Turnstile 验证失败"))
                    .when(adminConfigValidationService)
                    .verifyLoginTurnstileConfigIfRequired(request, currentConfig, "127.0.0.1");

            assertThrows(BizException.class, () -> controller.updateSecuritySetting(request));

            verify(systemConfigService, never()).updateSystemConfig(org.mockito.ArgumentMatchers.any());
        }

    }

    @Nested
    @DisplayName("局部修改显示设置")
    class PatchViewSettingTest {

        @Test
        @DisplayName("应只更新传入字段")
        void patchViewSetting_shouldOnlyUpdatePatchedField() {
            PatchViewConfigRequest request = new PatchViewConfigRequest();
            request.setRootViewMode(RootViewModeEnum.MIXED);

            controller.patchViewSetting(request);

            ArgumentCaptor<SystemConfigDTO> captor = ArgumentCaptor.forClass(SystemConfigDTO.class);
            verify(systemConfigService).updateSystemConfig(captor.capture());
            assertEquals(RootViewModeEnum.MIXED, captor.getValue().getRootViewMode());
            assertNull(captor.getValue().getSiteName());
        }

    }

}