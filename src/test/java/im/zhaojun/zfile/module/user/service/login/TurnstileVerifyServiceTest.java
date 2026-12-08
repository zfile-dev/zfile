package im.zhaojun.zfile.module.user.service.login;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.user.service.login.TurnstileVerifyService.TurnstileConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClientException;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link TurnstileVerifyService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("TurnstileVerifyService 单元测试")
class TurnstileVerifyServiceTest {

    @Mock
    private TurnstileClient turnstileClient;

    private TurnstileVerifyService turnstileVerifyService;

    private SystemConfigDTO systemConfig;

    @BeforeEach
    void setUp() {
        turnstileVerifyService = new TurnstileVerifyService();
        ReflectionTestUtils.setField(turnstileVerifyService, "turnstileClient", turnstileClient);
        systemConfig = createSystemConfig();
    }

    @Nested
    @DisplayName("verify")
    class VerifyTest {

        @Test
        @DisplayName("配置缺失时应抛出配置异常且不请求远程服务")
        void verify_configMissing_shouldThrowConfigInvalid() {
            systemConfig.setLoginTurnstileSecretKey("");

            BizException exception = assertThrows(BizException.class,
                    () -> turnstileVerifyService.verify(systemConfig, "token", "10.0.0.8"));

            assertEquals(ErrorCode.BIZ_TURNSTILE_CONFIG_INVALID.getCode(), exception.getCode());
            verifyNoInteractions(turnstileClient);
        }

        @Test
        @DisplayName("Token 为空时应抛出校验失败且不请求远程服务")
        void verify_tokenBlank_shouldThrowVerifyFailed() {
            BizException exception = assertThrows(BizException.class,
                    () -> turnstileVerifyService.verify(systemConfig, "", "10.0.0.8"));

            assertEquals(ErrorCode.BIZ_TURNSTILE_VERIFY_FAILED.getCode(), exception.getCode());
            verifyNoInteractions(turnstileClient);
        }

        @Test
        @DisplayName("远程返回成功且 action 为 login 时应通过")
        void verify_successLoginAction_shouldPass() {
            when(turnstileClient.verify("secret-key", "token", "10.0.0.8"))
                    .thenReturn("{\"success\":true,\"action\":\"login\",\"hostname\":\"example.com\"}");

            assertDoesNotThrow(() -> turnstileVerifyService.verify(systemConfig, "token", "10.0.0.8"));
        }

        @Test
        @DisplayName("注册场景 action 匹配时应通过")
        void verify_successRegisterAction_shouldPass() {
            when(turnstileClient.verify("secret-key", "token", "10.0.0.8"))
                    .thenReturn("{\"success\":true,\"action\":\"register\"}");

            assertDoesNotThrow(() -> turnstileVerifyService.verify(
                    "site-key", "secret-key", "token", "10.0.0.8", "register"));
        }

        @ParameterizedTest(name = "[{index}] {0}")
        @ValueSource(strings = {
                "{\"success\":true,\"action\":\"register\"}",
                "{\"success\":false,\"error-codes\":[\"timeout-or-duplicate\"]}"
        })
        @DisplayName("远程返回失败或 action 不匹配时应抛出校验失败")
        void verify_rejectedResponse_shouldThrowVerifyFailed(String response) {
            when(turnstileClient.verify("secret-key", "token", "10.0.0.8")).thenReturn(response);

            BizException exception = assertThrows(BizException.class,
                    () -> turnstileVerifyService.verify(systemConfig, "token", "10.0.0.8"));

            assertEquals(ErrorCode.BIZ_TURNSTILE_VERIFY_FAILED.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("远程请求异常时报告校验服务不可用并保留原异常，不按校验失败处理")
        void verify_clientException_shouldThrowServiceUnavailable() {
            RestClientException timeout = new RestClientException("timeout");
            when(turnstileClient.verify("secret-key", "token", "10.0.0.8")).thenThrow(timeout);

            SystemException exception = assertThrows(SystemException.class,
                    () -> turnstileVerifyService.verify(systemConfig, "token", "10.0.0.8"));

            assertEquals(ErrorCode.SYSTEM_TURNSTILE_UNAVAILABLE.getCode(), exception.getCode());
            assertSame(timeout, exception.getCause());
        }

        @Test
        @DisplayName("远程返回空响应时报告校验服务不可用")
        void verify_emptyResponse_shouldThrowServiceUnavailable() {
            when(turnstileClient.verify("secret-key", "token", "10.0.0.8")).thenReturn("");

            SystemException exception = assertThrows(SystemException.class,
                    () -> turnstileVerifyService.verify(systemConfig, "token", "10.0.0.8"));

            assertEquals(ErrorCode.SYSTEM_TURNSTILE_UNAVAILABLE.getCode(), exception.getCode());
        }

    }

    @Nested
    @DisplayName("verifyConfigIfChanged")
    class VerifyConfigIfChangedTest {

        private static final TurnstileConfig CURRENT = new TurnstileConfig(true, "site-key", "secret-key");

        static Stream<Arguments> skippedConfigs() {
            return Stream.of(
                    Arguments.of(Named.of("关闭且修改 Key", new TurnstileConfig(false, "new-site", "new-secret"))),
                    Arguments.of(Named.of("保持启用且 Key 未变", new TurnstileConfig(true, "site-key", "secret-key"))));
        }

        static Stream<Arguments> changedConfigs() {
            return Stream.of(
                    Arguments.of(Named.of("首次启用且 Key 未变", new TurnstileConfig(false, "site-key", "secret-key")),
                            new TurnstileConfig(true, "site-key", "secret-key")),
                    Arguments.of(Named.of("修改 Site Key", CURRENT), new TurnstileConfig(true, "new-site", "secret-key")),
                    Arguments.of(Named.of("修改 Secret Key", CURRENT), new TurnstileConfig(true, "site-key", "new-secret")));
        }

        @ParameterizedTest
        @MethodSource("skippedConfigs")
        @DisplayName("待保存配置未启用，或已启用配置的 Key 未变化时不校验 Token")
        void verifyConfigIfChanged_disabledOrUnchanged_skipsVerification(TurnstileConfig updated) {
            turnstileVerifyService.verifyConfigIfChanged(CURRENT, updated, "token", "10.0.0.8", "login_config");

            verifyNoInteractions(turnstileClient);
        }

        @ParameterizedTest
        @MethodSource("changedConfigs")
        @DisplayName("启用后的配置与当前配置不同时，用待保存的 Secret Key 校验 Token")
        void verifyConfigIfChanged_changed_verifiesWithUpdatedSecret(TurnstileConfig current, TurnstileConfig updated) {
            when(turnstileClient.verify(updated.secretKey(), "token", "10.0.0.8"))
                    .thenReturn("{\"success\":true,\"action\":\"login_config\"}");

            assertDoesNotThrow(() -> turnstileVerifyService.verifyConfigIfChanged(
                    current, updated, "token", "10.0.0.8", "login_config"));

            verify(turnstileClient).verify(updated.secretKey(), "token", "10.0.0.8");
        }

        @Test
        @DisplayName("远程校验未通过时返回配置验证失败并保留原异常")
        void verifyConfigIfChanged_remoteFailed_throwsConfigVerifyFailedWithCause() {
            TurnstileConfig updated = new TurnstileConfig(true, "site-key", "new-secret");
            when(turnstileClient.verify("new-secret", "token", "10.0.0.8"))
                    .thenReturn("{\"success\":false}");

            BizException exception = assertThrows(BizException.class, () -> turnstileVerifyService
                    .verifyConfigIfChanged(CURRENT, updated, "token", "10.0.0.8", "login_config"));

            assertEquals(ErrorCode.BIZ_LOGIN_TURNSTILE_CONFIG_VERIFY_FAILED.getCode(), exception.getCode());
            BizException cause = (BizException) exception.getCause();
            assertEquals(ErrorCode.BIZ_TURNSTILE_VERIFY_FAILED.getCode(), cause.getCode());
        }

        @Test
        @DisplayName("Key 缺失等其他校验错误原样抛出且不请求远程服务")
        void verifyConfigIfChanged_configInvalid_propagatesUnchanged() {
            TurnstileConfig updated = new TurnstileConfig(true, "site-key", "");

            BizException exception = assertThrows(BizException.class, () -> turnstileVerifyService
                    .verifyConfigIfChanged(CURRENT, updated, "token", "10.0.0.8", "login_config"));

            assertEquals(ErrorCode.BIZ_TURNSTILE_CONFIG_INVALID.getCode(), exception.getCode());
            verifyNoInteractions(turnstileClient);
        }

    }

    private SystemConfigDTO createSystemConfig() {
        SystemConfigDTO config = new SystemConfigDTO();
        config.setLoginTurnstileSiteKey("site-key");
        config.setLoginTurnstileSecretKey("secret-key");
        return config;
    }

}