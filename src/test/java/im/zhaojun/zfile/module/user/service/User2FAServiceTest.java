package im.zhaojun.zfile.module.user.service;

import dev.samstevens.totp.code.CodeVerifier;
import dev.samstevens.totp.code.HashingAlgorithm;
import dev.samstevens.totp.qr.QrDataFactory;
import dev.samstevens.totp.secret.SecretGenerator;
import im.zhaojun.zfile.core.config.totp.TotpAutoConfiguration;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.user.mapper.User2FAMapper;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.entity.User2FA;
import im.zhaojun.zfile.module.user.model.result.LoginTwoFactorAuthenticatorResult;
import im.zhaojun.zfile.module.user.model.result.TwoFAStatusResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("用户 2FA Service")
class User2FAServiceTest {

    private final User2FAMapper user2FAMapper = mock(User2FAMapper.class);

    private final UserMapper userMapper = mock(UserMapper.class);

    private final SecretGenerator secretGenerator = mock(SecretGenerator.class);

    private final CodeVerifier verifier = mock(CodeVerifier.class);

    private final AuditLogService auditLogService = mock(AuditLogService.class);

    @Nested
    @DisplayName("setupDevice")
    class SetupDeviceTest {

        @Test
        @DisplayName("用户不存在时抛出业务异常")
        void setupDevice_userNotExist_shouldThrowBizException() {
            User2FAService service = createService();
            when(userMapper.selectById(1)).thenReturn(null);

            BizException exception = assertThrows(BizException.class, () -> service.setupDevice(1));

            assertEquals(ErrorCode.BIZ_USER_NOT_EXIST.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("生成二维码 URI 和密钥")
        void setupDevice_shouldReturnQrUriAndSecret() {
            User2FAService service = createService();
            User user = new User();
            user.setUsername("demo");
            when(userMapper.selectById(1)).thenReturn(user);
            when(secretGenerator.generate()).thenReturn("secret-key");

            LoginTwoFactorAuthenticatorResult result = service.setupDevice(1);

            assertEquals("secret-key", result.getSecret());
            assertTrue(result.getQrcode().contains("otpauth://totp/"));
            assertTrue(result.getQrcode().contains("ZFile%3Ademo"));
        }

    }

    @Nested
    @DisplayName("deviceVerify")
    class DeviceVerifyTest {

        @Test
        @DisplayName("首次绑定时新增 2FA 配置")
        void deviceVerify_firstBind_shouldInsert() {
            User2FAService service = createService();
            when(verifier.isValidCode("secret", "123456")).thenReturn(true);
            when(user2FAMapper.findByUserId(1)).thenReturn(null);

            service.deviceVerify(1, "secret", "123456");

            verify(user2FAMapper).insert(any(User2FA.class));
        }

        @Test
        @DisplayName("已有配置时更新 2FA 配置")
        void deviceVerify_existingConfig_shouldUpdate() {
            User2FAService service = createService();
            User2FA user2FA = new User2FA();
            user2FA.setId(10);
            user2FA.setUserId(1);
            when(verifier.isValidCode("secret", "123456")).thenReturn(true);
            when(user2FAMapper.findByUserId(1)).thenReturn(user2FA);

            service.deviceVerify(1, "secret", "123456");

            verify(user2FAMapper).updateById(user2FA);
            assertEquals("secret", user2FA.getSecret());
            assertTrue(user2FA.getEnabled());
            assertNotNull(user2FA.getUpdatedAt());
        }

    }

    @Nested
    @DisplayName("toggleEnabled")
    class ToggleEnabledTest {

        @Test
        @DisplayName("未配置 2FA 时抛出业务异常")
        void toggleEnabled_notConfigured_shouldThrowBizException() {
            User2FAService service = createService();
            when(user2FAMapper.findByUserId(1)).thenReturn(null);

            BizException exception = assertThrows(BizException.class, () -> service.toggleEnabled(1, false));

            assertEquals(ErrorCode.BIZ_2FA_NOT_CONFIGURED.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("切换启用状态时更新配置")
        void toggleEnabled_existingConfig_shouldUpdate() {
            User2FAService service = createService();
            User2FA user2FA = new User2FA();
            user2FA.setId(10);
            user2FA.setEnabled(true);
            when(user2FAMapper.findByUserId(1)).thenReturn(user2FA);

            service.toggleEnabled(1, false);

            assertEquals(false, user2FA.getEnabled());
            verify(user2FAMapper).updateById(user2FA);
            verify(auditLogService).success(AuditLogActionEnum.USER_2FA_UPDATE, "USER", 1, null,
                    "暂时禁用 2FA", Map.of(
                            "changedFields", List.of("enabled"),
                            "changes", List.of(Map.of(
                                    "field", "enabled", "oldValue", true, "newValue", false))));
        }

    }

    @Test
    @DisplayName("验证码错误时抛出业务异常")
    void checkCode_invalidCode_shouldThrowBizException() {
        User2FAService service = createService();
        when(verifier.isValidCode("secret", "000000")).thenReturn(false);

        BizException exception = assertThrows(BizException.class, () -> service.checkCode("secret", "000000"));

        assertEquals(ErrorCode.BIZ_2FA_CODE_ERROR.getCode(), exception.getCode());
    }

    @Test
    @DisplayName("未填写验证码时按验证失败抛出业务异常")
    void checkCode_nullCode_shouldThrowBizException() {
        User2FAService service = createService(new TotpAutoConfiguration().codeVerifier());

        BizException exception = assertThrows(BizException.class,
                () -> service.checkCode("JBSWY3DPEHPK3PXP", null));

        assertEquals(ErrorCode.BIZ_2FA_CODE_ERROR.getCode(), exception.getCode());
    }

    @ParameterizedTest
    @CsvSource({"missing,false,false", "disabled,true,false", "enabled,true,true"})
    @DisplayName("2FA 状态按是否已配置和是否启用分别返回")
    void getStatus_shouldReturnConfiguredAndEnabled(String record, boolean configured, boolean enabled) {
        User2FAService service = createService();
        User2FA user2FA = null;
        if (!"missing".equals(record)) {
            user2FA = new User2FA();
            user2FA.setEnabled(enabled);
        }
        when(user2FAMapper.findByUserId(7)).thenReturn(user2FA);

        TwoFAStatusResult status = service.getStatus(7);

        assertEquals(configured, status.getConfigured());
        assertEquals(enabled, status.getEnabled());
    }

    @Test
    @DisplayName("删除 2FA 配置时按用户 ID 删除")
    void disable_shouldDeleteByUserId() {
        User2FAService service = createService();

        service.disable(1);

        verify(user2FAMapper).deleteByUserId(1);
    }

    private User2FAService createService() {
        return createService(verifier);
    }

    private User2FAService createService(CodeVerifier codeVerifier) {
        return new User2FAService(user2FAMapper, userMapper, secretGenerator,
                new QrDataFactory(HashingAlgorithm.SHA1, 6, 30), codeVerifier, auditLogService);
    }

}