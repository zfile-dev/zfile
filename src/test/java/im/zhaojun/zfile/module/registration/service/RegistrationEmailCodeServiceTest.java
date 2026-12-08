package im.zhaojun.zfile.module.registration.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigLoader;
import im.zhaojun.zfile.module.mail.model.enums.MailTemplateType;
import im.zhaojun.zfile.module.registration.mapper.RegistrationEmailCodeMapper;
import im.zhaojun.zfile.module.registration.model.entity.RegistrationEmailCode;
import im.zhaojun.zfile.module.user.service.UserAccountIdentifierService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("RegistrationEmailCodeService 单元测试")
class RegistrationEmailCodeServiceTest {

    @Mock
    private RegistrationEmailCodeMapper registrationEmailCodeMapper;

    @Mock
    private EmailCodeEngine emailCodeEngine;

    @Mock
    private RegistrationConfigService registrationConfigService;

    @Mock
    private SystemConfigLoader systemConfigLoader;

    @Mock
    private UserAccountIdentifierService userAccountIdentifierService;

    @InjectMocks
    private RegistrationEmailCodeService registrationEmailCodeService;

    @Test
    @DisplayName("校验时按标准化邮箱读取注册验证码记录")
    @SuppressWarnings("unchecked")
    void verify_normalizesEmailAndReadsRecordByEmail() {
        EmailCodeEngine.VerifiedCode verified = new EmailCodeEngine.VerifiedCode(7, "send-token", "user@example.com");
        ArgumentCaptor<EmailCodeEngine.Store<String>> store = ArgumentCaptor.forClass(EmailCodeEngine.Store.class);
        when(emailCodeEngine.verify(store.capture(), eq("user@example.com"), eq("user@example.com"), eq("123456")))
                .thenReturn(verified);
        RegistrationEmailCode record = new RegistrationEmailCode();
        when(registrationEmailCodeMapper.findByEmail("user@example.com")).thenReturn(record);
        when(userAccountIdentifierService.normalizeEmail(" USER@Example.com ")).thenReturn("user@example.com");

        assertSame(verified, registrationEmailCodeService.verify(" USER@Example.com ", "123456"));
        assertSame(record, store.getValue().find("user@example.com"));
    }

    @Nested
    @DisplayName("sendCode")
    class SendCodeTest {

        private SystemConfigDTO config;

        @BeforeEach
        void setUpConfig() {
            config = new SystemConfigDTO();
            config.setRegistrationEmailVerificationEnabled(true);
            when(systemConfigLoader.loadSystemConfig()).thenReturn(config);
        }

        @Test
        @DisplayName("邮箱可用时按标准化邮箱发送注册验证码模板")
        void sendCode_available_sendsRegisterCodeToNormalizedEmail() {
            when(userAccountIdentifierService.normalizeEmail(" USER@Example.com ")).thenReturn("user@example.com");

            registrationEmailCodeService.sendCode(" USER@Example.com ", "10.0.0.1", "entry");

            verify(userAccountIdentifierService).validateAvailable(null, "user@example.com", null);
            verify(emailCodeEngine).send(any(), eq("user@example.com"), eq("user@example.com"),
                    eq(MailTemplateType.REGISTER_CODE), eq("10.0.0.1"), eq(config));
        }

        @Test
        @DisplayName("注册未开放时拒绝并且不查询用户")
        void sendCode_registrationUnavailable_rejected() {
            BizException disabled = new BizException(ErrorCode.BIZ_REGISTRATION_DISABLED);
            doThrow(disabled).when(registrationConfigService).requireRegistrationAvailable(config, "entry");

            BizException exception = assertThrows(BizException.class,
                    () -> registrationEmailCodeService.sendCode("user@example.com", "10.0.0.1", "entry"));

            assertSame(disabled, exception);
            verifyNoInteractions(emailCodeEngine);
            verify(userAccountIdentifierService, never()).validateAvailable(any(), any(), any());
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(booleans = false)
        @DisplayName("未开启邮箱验证时拒绝发送验证码")
        void sendCode_emailVerificationDisabled_rejected(Boolean enabled) {
            config.setRegistrationEmailVerificationEnabled(enabled);

            BizException exception = assertThrows(BizException.class,
                    () -> registrationEmailCodeService.sendCode("user@example.com", "10.0.0.1", "entry"));

            assertEquals(ErrorCode.BIZ_REGISTRATION_EMAIL_REQUIRED.getCode(), exception.getCode());
            verifyNoInteractions(emailCodeEngine);
            verify(userAccountIdentifierService, never()).validateAvailable(any(), any(), any());
        }

        @Test
        @DisplayName("邮箱已被占用或与用户名冲突时拒绝且不发送验证码")
        void sendCode_identifierUnavailable_rejected() {
            when(userAccountIdentifierService.normalizeEmail("user@example.com")).thenReturn("user@example.com");
            BizException taken = new BizException(ErrorCode.BIZ_REGISTRATION_EMAIL_EXIST);
            doThrow(taken).when(userAccountIdentifierService).validateAvailable(null, "user@example.com", null);

            BizException exception = assertThrows(BizException.class,
                    () -> registrationEmailCodeService.sendCode("user@example.com", "10.0.0.1", "entry"));

            assertSame(taken, exception);
            verifyNoInteractions(emailCodeEngine);
        }

    }

}