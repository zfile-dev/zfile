package im.zhaojun.zfile.module.registration.service;

import im.zhaojun.zfile.module.user.service.login.TurnstileVerifyService;
import im.zhaojun.zfile.module.user.service.login.TurnstileVerifyService.TurnstileConfig;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.mail.model.result.MailConfigResult;
import im.zhaojun.zfile.module.mail.service.MailConfigService;
import im.zhaojun.zfile.module.registration.model.result.RegistrationConfigResult;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import im.zhaojun.zfile.module.registration.model.request.UpdateRegistrationConfigRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("RegistrationConfigService 单元测试")
class RegistrationConfigServiceTest {

    @Mock
    private TurnstileVerifyService turnstileVerifyService;

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private MailConfigService mailConfigService;

    @InjectMocks
    private RegistrationConfigService registrationConfigService;

    @Nested
    @DisplayName("邮箱验证码配置读取")
    class EmailCodeConfigTest {

        @Test
        @DisplayName("有效配置按原值返回")
        void validValues_returnConfiguredValues() {
            SystemConfigDTO config = new SystemConfigDTO();
            config.setRegistrationEmailCodeExpireMinutes(15);
            config.setRegistrationEmailCodeResendSeconds(90);

            assertEquals(15, registrationConfigService.resolveExpireMinutes(config));
            assertEquals(90, registrationConfigService.resolveResendSeconds(config));
        }

        @Test
        @DisplayName("配置缺失时不返回伪造默认值")
        void missingValues_throw() {
            SystemConfigDTO config = new SystemConfigDTO();

            assertThrows(SystemException.class, () -> registrationConfigService.resolveExpireMinutes(config));
            assertThrows(SystemException.class, () -> registrationConfigService.resolveResendSeconds(config));
        }

    }

    @Nested
    @DisplayName("requireRegistrationAvailable")
    class RequireRegistrationAvailableTest {

        @ParameterizedTest(name = "[{index}] secureEntry={0}, entry={1}")
        @CsvSource(value = {"NIL, NIL", "secret, secret"}, nullValues = "NIL")
        @DisplayName("注册开启且未设置安全入口或入口一致时放行")
        void enabled_entryAllowed_passes(String secureEntry, String entry) {
            SystemConfigDTO config = new SystemConfigDTO();
            config.setRegistrationEnabled(true);
            config.setSecureLoginEntry(secureEntry);

            assertDoesNotThrow(() -> registrationConfigService.requireRegistrationAvailable(config, entry));
        }

        @ParameterizedTest(name = "[{index}] enabled={0}, secureEntry={1}, entry={2}")
        @CsvSource(value = {
                "false, NIL, NIL",
                "NIL, NIL, NIL",
                "true, secret, other",
                "true, secret, NIL"
        }, nullValues = "NIL")
        @DisplayName("注册关闭、开关缺失或安全入口不一致时拒绝")
        void unavailable_rejects(Boolean enabled, String secureEntry, String entry) {
            SystemConfigDTO config = new SystemConfigDTO();
            config.setRegistrationEnabled(enabled);
            config.setSecureLoginEntry(secureEntry);

            assertRegistrationDisabled(config, entry);
        }

        private void assertRegistrationDisabled(SystemConfigDTO config, String entry) {
            BizException exception = assertThrows(BizException.class,
                    () -> registrationConfigService.requireRegistrationAvailable(config, entry));

            assertEquals(ErrorCode.BIZ_REGISTRATION_DISABLED.getCode(), exception.getCode());
        }

    }

    @Nested
    @DisplayName("updateConfig")
    class UpdateConfigTest {

        @Test
        @DisplayName("Secret Key 留空时应保留已保存值")
        void updateConfig_blankSecret_shouldKeepExistingSecret() {
            SystemConfigDTO current = currentConfig();
            when(systemConfigService.getSystemConfig()).thenReturn(current);
            UpdateRegistrationConfigRequest request = new UpdateRegistrationConfigRequest();
            request.setRegistrationTurnstileEnabled(true);
            request.setRegistrationTurnstileSiteKey("new-site-key");
            request.setRegistrationTurnstileSecretKey("");

            request.setRegistrationTurnstileToken("config-token");
            registrationConfigService.updateConfig(request, null);

            ArgumentCaptor<SystemConfigDTO> captor = ArgumentCaptor.forClass(SystemConfigDTO.class);
            verify(systemConfigService).updateSystemConfig(captor.capture());
            assertEquals("new-site-key", captor.getValue().getRegistrationTurnstileSiteKey());
            assertNull(captor.getValue().getRegistrationTurnstileSecretKey());
            verify(turnstileVerifyService).verifyConfigIfChanged(currentTurnstile(),
                    new TurnstileConfig(true, "new-site-key", "saved-secret"), "config-token", null, "registration_config");
        }

        @Test
        @DisplayName("保存时不修正 Turnstile Key")
        void updateConfig_keysWithSpaces_preservesOriginalValues() {
            when(systemConfigService.getSystemConfig()).thenReturn(currentConfig());
            UpdateRegistrationConfigRequest request = new UpdateRegistrationConfigRequest();
            request.setRegistrationTurnstileEnabled(true);
            request.setRegistrationTurnstileSiteKey(" site-key ");
            request.setRegistrationTurnstileSecretKey(" secret-key ");

            request.setRegistrationTurnstileToken("config-token");
            registrationConfigService.updateConfig(request, null);

            ArgumentCaptor<SystemConfigDTO> captor = ArgumentCaptor.forClass(SystemConfigDTO.class);
            verify(systemConfigService).updateSystemConfig(captor.capture());
            assertEquals(" site-key ", captor.getValue().getRegistrationTurnstileSiteKey());
            assertEquals(" secret-key ", captor.getValue().getRegistrationTurnstileSecretKey());
            verify(turnstileVerifyService).verifyConfigIfChanged(currentTurnstile(),
                    new TurnstileConfig(true, " site-key ", " secret-key "), "config-token", null, "registration_config");
        }

        @Test
        @DisplayName("启用 Turnstile 并清空 Secret Key 时应拒绝保存")
        void updateConfig_enabledAndClearSecret_shouldReject() {
            when(systemConfigService.getSystemConfig()).thenReturn(currentConfig());
            UpdateRegistrationConfigRequest request = new UpdateRegistrationConfigRequest();
            request.setRegistrationTurnstileEnabled(true);
            request.setRegistrationTurnstileSiteKey("site-key");
            request.setClearRegistrationTurnstileSecretKey(true);

            BizException exception = assertThrows(BizException.class,
                    () -> registrationConfigService.updateConfig(request, null));

            assertEquals(ErrorCode.BIZ_TURNSTILE_CONFIG_INVALID.getCode(), exception.getCode());
            verify(systemConfigService, never()).updateSystemConfig(any(SystemConfigDTO.class));
        }

    }

    @Nested
    @DisplayName("配置读取")
    class ReadConfigTest {

        @Test
        @DisplayName("管理员配置包含邮件配置状态和 Secret 是否已配置，但不返回 Secret 本身")
        void getAdminConfig_includesMailAndSecretState() {
            SystemConfigDTO config = validTimingConfig();
            config.setRegistrationEnabled(true);
            config.setRegistrationTurnstileSecretKey("saved-secret");
            config.setRegistrationTurnstileSiteKey("site-key");
            MailConfigResult mailResult = new MailConfigResult();
            mailResult.setConfigured(true);
            when(systemConfigService.getSystemConfig()).thenReturn(config);
            when(mailConfigService.getConfigResult()).thenReturn(mailResult);

            RegistrationConfigResult result = registrationConfigService.getAdminConfig();

            assertTrue(result.getRegistrationEnabled());
            assertEquals(true, result.getMailConfigured());
            assertEquals(true, result.getRegistrationTurnstileSecretConfigured());
            assertEquals("site-key", result.getRegistrationTurnstileSiteKey());
            assertEquals(15, result.getRegistrationEmailCodeExpireMinutes());
            assertEquals(90, result.getRegistrationEmailCodeResendSeconds());
            assertFalse(result.getRegistrationEmailVerificationEnabled());
        }

        @Test
        @DisplayName("管理员配置中空白 Secret 视为未配置")
        void getAdminConfig_blankSecret_notConfigured() {
            SystemConfigDTO config = validTimingConfig();
            config.setRegistrationTurnstileSecretKey(" ");
            when(systemConfigService.getSystemConfig()).thenReturn(config);
            when(mailConfigService.getConfigResult()).thenReturn(new MailConfigResult());

            assertEquals(false, registrationConfigService.getAdminConfig().getRegistrationTurnstileSecretConfigured());
        }

        @Test
        @DisplayName("前台配置在入口匹配时返回开关，未启用 Turnstile 时不暴露 Site Key，也不查询邮件配置")
        void getPublicConfig_matchingEntry_hidesUnusedSiteKey() {
            SystemConfigDTO config = validTimingConfig();
            config.setRegistrationEnabled(true);
            config.setSecureLoginEntry("secret");
            config.setRegistrationTurnstileSiteKey("site-key");
            when(systemConfigService.getSystemConfig()).thenReturn(config);

            RegistrationConfigResult result = registrationConfigService.getPublicConfig("secret");

            assertTrue(result.getRegistrationEnabled());
            assertNull(result.getRegistrationTurnstileSiteKey());
            assertNull(result.getMailConfigured());
            assertNull(result.getRegistrationTurnstileSecretConfigured());
            verifyNoInteractions(mailConfigService);
        }

        @Test
        @DisplayName("前台配置在启用 Turnstile 时返回 Site Key")
        void getPublicConfig_turnstileEnabled_exposesSiteKey() {
            SystemConfigDTO config = validTimingConfig();
            config.setRegistrationTurnstileEnabled(true);
            config.setRegistrationTurnstileSiteKey("site-key");
            when(systemConfigService.getSystemConfig()).thenReturn(config);

            assertEquals("site-key", registrationConfigService.getPublicConfig(null).getRegistrationTurnstileSiteKey());
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"other", ""})
        @DisplayName("前台入口与安全入口不一致时按注册关闭返回")
        void getPublicConfig_mismatchedEntry_reportsRegistrationDisabled(String entry) {
            SystemConfigDTO config = validTimingConfig();
            config.setRegistrationEnabled(true);
            config.setSecureLoginEntry("secret");
            when(systemConfigService.getSystemConfig()).thenReturn(config);

            assertFalse(registrationConfigService.getPublicConfig(entry).getRegistrationEnabled());
        }

    }

    @Nested
    @DisplayName("updateConfig 校验分支")
    class UpdateConfigBranchTest {

        @Test
        @DisplayName("开启邮箱验证但邮件服务未配置时拒绝，且不读取或保存系统配置")
        void updateConfig_emailVerificationWithoutMailConfig_rejected() {
            MailConfigResult mailResult = new MailConfigResult();
            mailResult.setConfigured(false);
            when(mailConfigService.getConfigResult()).thenReturn(mailResult);
            UpdateRegistrationConfigRequest request = new UpdateRegistrationConfigRequest();
            request.setRegistrationEmailVerificationEnabled(true);

            BizException exception = assertThrows(BizException.class,
                    () -> registrationConfigService.updateConfig(request, "1.1.1.1"));

            assertEquals(ErrorCode.BIZ_MAIL_CONFIG_INVALID.getCode(), exception.getCode());
            verifyNoInteractions(systemConfigService);
        }

        @Test
        @DisplayName("邮件服务已配置时允许开启邮箱验证，且只提交请求中出现的字段")
        void updateConfig_emailVerificationWithMailConfig_savesOnlyRequestedFields() {
            MailConfigResult mailResult = new MailConfigResult();
            mailResult.setConfigured(true);
            when(mailConfigService.getConfigResult()).thenReturn(mailResult);
            when(systemConfigService.getSystemConfig()).thenReturn(new SystemConfigDTO());
            UpdateRegistrationConfigRequest request = new UpdateRegistrationConfigRequest();
            request.setRegistrationEmailVerificationEnabled(true);
            request.setRegistrationEmailCodeExpireMinutes(10);

            registrationConfigService.updateConfig(request, "1.1.1.1");

            SystemConfigDTO saved = capturedUpdate();
            assertEquals(true, saved.getRegistrationEmailVerificationEnabled());
            assertEquals(10, saved.getRegistrationEmailCodeExpireMinutes());
            assertNull(saved.getRegistrationEnabled());
            assertNull(saved.getRegistrationInviteRequired());
            assertNull(saved.getRegistrationImageCaptchaEnabled());
            assertNull(saved.getRegistrationTurnstileEnabled());
            assertNull(saved.getRegistrationTurnstileSiteKey());
            assertNull(saved.getRegistrationTurnstileSecretKey());
            assertNull(saved.getRegistrationEmailCodeResendSeconds());
        }

        @Test
        @DisplayName("提交与当前相同的 Turnstile 开关和 Site Key 时，待保存配置与当前配置一致")
        void updateConfig_unchangedTurnstile_passesCurrentConfig() {
            when(systemConfigService.getSystemConfig()).thenReturn(currentConfig());
            UpdateRegistrationConfigRequest request = new UpdateRegistrationConfigRequest();
            request.setRegistrationTurnstileEnabled(true);
            request.setRegistrationTurnstileSiteKey("site-key");
            request.setRegistrationInviteRequired(true);

            registrationConfigService.updateConfig(request, null);

            verify(turnstileVerifyService).verifyConfigIfChanged(currentTurnstile(), currentTurnstile(),
                    null, null, "registration_config");
            SystemConfigDTO saved = capturedUpdate();
            assertEquals("site-key", saved.getRegistrationTurnstileSiteKey());
            assertNull(saved.getRegistrationTurnstileSecretKey());
            assertEquals(true, saved.getRegistrationInviteRequired());
        }

        @Test
        @DisplayName("当前已启用 Turnstile 时仅修改其他开关会沿用已保存的 Turnstile 配置")
        void updateConfig_turnstileSwitchOmitted_inheritsCurrentState() {
            when(systemConfigService.getSystemConfig()).thenReturn(currentConfig());
            UpdateRegistrationConfigRequest request = new UpdateRegistrationConfigRequest();
            request.setRegistrationEnabled(true);

            registrationConfigService.updateConfig(request, null);

            verify(turnstileVerifyService).verifyConfigIfChanged(currentTurnstile(), currentTurnstile(),
                    null, null, "registration_config");
            assertEquals(true, capturedUpdate().getRegistrationEnabled());
        }

        @Test
        @DisplayName("当前已启用 Turnstile 但缺少密钥时，未显式关闭的更新被拒绝")
        void updateConfig_inheritedEnabledWithoutSecret_rejected() {
            SystemConfigDTO current = currentConfig();
            current.setRegistrationTurnstileSecretKey(null);
            when(systemConfigService.getSystemConfig()).thenReturn(current);

            BizException exception = assertThrows(BizException.class,
                    () -> registrationConfigService.updateConfig(new UpdateRegistrationConfigRequest(), null));

            assertEquals(ErrorCode.BIZ_TURNSTILE_CONFIG_INVALID.getCode(), exception.getCode());
            verify(systemConfigService, never()).updateSystemConfig(any(SystemConfigDTO.class));
        }

        @Test
        @DisplayName("关闭 Turnstile 时不要求密钥")
        void updateConfig_disableTurnstile_withoutKeysAllowed() {
            SystemConfigDTO current = new SystemConfigDTO();
            when(systemConfigService.getSystemConfig()).thenReturn(current);
            UpdateRegistrationConfigRequest request = new UpdateRegistrationConfigRequest();
            request.setRegistrationTurnstileEnabled(false);

            registrationConfigService.updateConfig(request, null);

            assertEquals(false, capturedUpdate().getRegistrationTurnstileEnabled());
        }

        @Test
        @DisplayName("清除 Secret Key 时写入空串")
        void updateConfig_clearSecretWhileDisabling_savesEmptySecret() {
            when(systemConfigService.getSystemConfig()).thenReturn(currentConfig());
            UpdateRegistrationConfigRequest request = new UpdateRegistrationConfigRequest();
            request.setRegistrationTurnstileEnabled(false);
            request.setClearRegistrationTurnstileSecretKey(true);

            registrationConfigService.updateConfig(request, null);

            assertEquals("", capturedUpdate().getRegistrationTurnstileSecretKey());
        }

        @Test
        @DisplayName("Turnstile 配置校验失败时不保存配置")
        void updateConfig_turnstileVerifyFailed_notSaved() {
            when(systemConfigService.getSystemConfig()).thenReturn(currentConfig());
            BizException failure = new BizException(ErrorCode.BIZ_LOGIN_TURNSTILE_CONFIG_VERIFY_FAILED);
            doThrow(failure).when(turnstileVerifyService).verifyConfigIfChanged(any(), any(), any(), any(), any());
            UpdateRegistrationConfigRequest request = new UpdateRegistrationConfigRequest();
            request.setRegistrationTurnstileEnabled(true);
            request.setRegistrationTurnstileSiteKey("changed-site-key");

            BizException exception = assertThrows(BizException.class,
                    () -> registrationConfigService.updateConfig(request, null));

            assertSame(failure, exception);
            verify(systemConfigService, never()).updateSystemConfig(any(SystemConfigDTO.class));
        }

        @Test
        @DisplayName("当前未启用 Turnstile 时开启后的配置沿用已保存的 Key")
        void updateConfig_firstEnable_inheritsSavedKeys() {
            SystemConfigDTO current = currentConfig();
            current.setRegistrationTurnstileEnabled(false);
            when(systemConfigService.getSystemConfig()).thenReturn(current);
            UpdateRegistrationConfigRequest request = new UpdateRegistrationConfigRequest();
            request.setRegistrationTurnstileEnabled(true);
            request.setRegistrationTurnstileToken("token");

            registrationConfigService.updateConfig(request, "2.2.2.2");

            verify(turnstileVerifyService).verifyConfigIfChanged(new TurnstileConfig(false, "site-key", "saved-secret"),
                    new TurnstileConfig(true, "site-key", "saved-secret"), "token", "2.2.2.2", "registration_config");
        }

        private SystemConfigDTO capturedUpdate() {
            ArgumentCaptor<SystemConfigDTO> captor = ArgumentCaptor.forClass(SystemConfigDTO.class);
            verify(systemConfigService).updateSystemConfig(captor.capture());
            return captor.getValue();
        }

    }

    private SystemConfigDTO validTimingConfig() {
        SystemConfigDTO config = new SystemConfigDTO();
        config.setRegistrationEmailCodeExpireMinutes(15);
        config.setRegistrationEmailCodeResendSeconds(90);
        return config;
    }

    private TurnstileConfig currentTurnstile() {
        return new TurnstileConfig(true, "site-key", "saved-secret");
    }

    private SystemConfigDTO currentConfig() {
        SystemConfigDTO config = new SystemConfigDTO();
        config.setRegistrationTurnstileEnabled(true);
        config.setRegistrationTurnstileSiteKey("site-key");
        config.setRegistrationTurnstileSecretKey("saved-secret");
        return config;
    }

}