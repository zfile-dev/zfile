package im.zhaojun.zfile.module.user.service.login;

import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import im.zhaojun.zfile.core.config.mybatis.MyDatabaseIdProvider;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.service.SystemConfigLoader;
import im.zhaojun.zfile.module.mail.model.enums.MailTemplateType;
import im.zhaojun.zfile.module.mail.model.result.MailConfigResult;
import im.zhaojun.zfile.module.mail.service.MailConfigService;
import im.zhaojun.zfile.module.mail.service.MailDeliveryService;
import im.zhaojun.zfile.module.registration.service.EmailCodeEngine;
import im.zhaojun.zfile.module.registration.service.RegistrationConfigService;
import im.zhaojun.zfile.module.registration.service.VerificationCodeHasher;
import im.zhaojun.zfile.module.user.mapper.AccountEmailCodeMapper;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.enums.AccountEmailCodePurpose;
import im.zhaojun.zfile.module.user.model.request.EmailLoginRequest;
import im.zhaojun.zfile.module.user.service.AccountEmailCodeService;
import im.zhaojun.zfile.module.user.service.ExternalAccountPolicy;
import im.zhaojun.zfile.module.user.service.UserAccountIdentifierService;
import im.zhaojun.zfile.module.user.service.login.verify.impl.TwoFactorAuthLoginVerifyService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringBootTest(classes = EmailLoginServiceIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
class EmailLoginServiceIntegrationTest {

    private static final int ID = 98106;

    private static final String EMAIL = "verified-login@example.com";

    @Autowired
    private EmailLoginService service;

    @Autowired
    private UserMapper users;

    @Autowired
    private AccountEmailCodeMapper codes;

    @MockitoBean
    private MailConfigService mailConfig;

    @MockitoBean
    private MailDeliveryService delivery;

    @MockitoBean
    private SystemConfigLoader configLoader;

    @MockitoBean
    private RegistrationConfigService registration;

    @MockitoBean
    private LoginHumanVerificationService humanVerification;

    @MockitoBean
    private TwoFactorAuthLoginVerifyService twoFactor;

    @MockitoBean
    private LoginSecurityStateService security;

    @MockitoBean
    private ExternalAccountPolicy externalAccounts;

    private MailConfigResult config;

    @BeforeEach
    void setUp() {
        User user = new User();
        user.setId(ID);
        user.setUsername("email-login-fixture");
        user.setEnable(true);
        user.setEmail(EMAIL);
        user.setEmailVerified(true);
        user.setPassword("test-hash");
        user.setSalt("test-salt");
        users.insert(user);
        config = new MailConfigResult();
        config.setConfigured(true);
        config.setEmailLoginEnabled(true);
        when(mailConfig.getConfigResult()).thenReturn(config);
    }

    @AfterEach
    void cleanUp() {
        var code = codes.find(AccountEmailCodePurpose.LOGIN, ID);
        if (code != null) {
            codes.deleteById(code.getId());
        }
        users.deleteById(ID);
    }

    @Test
    void deliveredLoginCodeRequiresSecondFactorAndCanOnlyBeUsedOnce() {
        EmailLoginRequest request = deliveredCode();
        doThrow(new BizException(ErrorCode.BIZ_2FA_CODE_ERROR)).when(twoFactor).verify(ID, null);
        assertEquals(ErrorCode.BIZ_2FA_CODE_ERROR.getCode(),
                assertThrows(BizException.class, () -> service.authenticate(request)).getCode());

        request.setTwoFactorCode("123456");
        assertEquals(ID, service.authenticate(request).getId());
        request.setUsername(EMAIL);
        assertEquals(ErrorCode.BIZ_EMAIL_CODE_INVALID.getCode(),
                assertThrows(BizException.class, () -> service.authenticate(request)).getCode());
    }

    @ParameterizedTest
    @CsvSource({"true,false", "false,true"})
    void disabledLoginOrMissingSmtpRejectsSendingAndOutstandingCodes(boolean login, boolean smtp) {
        EmailLoginRequest request = deliveredCode();
        config.setEmailLoginEnabled(login);
        config.setConfigured(smtp);
        assertEquals(ErrorCode.BIZ_EMAIL_LOGIN_DISABLED.getCode(),
                assertThrows(BizException.class, () -> service.sendCode(EMAIL, "127.0.0.1")).getCode());
        assertEquals(ErrorCode.BIZ_EMAIL_LOGIN_DISABLED.getCode(),
                assertThrows(BizException.class, () -> service.authenticate(request)).getCode());
        verifyNoInteractions(humanVerification, twoFactor);
    }

    @Test
    void changingVerifiedEmailDuringAuthenticationInvalidatesTheDeliveredCode() {
        EmailLoginRequest request = deliveredCode();
        doAnswer(invocation -> {
            User current = users.selectById(ID);
            current.setEmail("changed@example.com");
            users.updateById(current);
            return null;
        }).when(twoFactor).verify(ID, null);
        assertEquals(ErrorCode.BIZ_EMAIL_CODE_INVALID.getCode(),
                assertThrows(BizException.class, () -> service.authenticate(request)).getCode());
    }

    @ParameterizedTest
    @ValueSource(strings = {"unverified", "disabled", "external", "unknown"})
    void onlyEligibleLocalAccountsReceiveLoginMail(String condition) {
        User current = users.selectById(ID);
        String email = EMAIL;
        switch (condition) {
            case "unverified" -> current.setEmailVerified(false);
            case "disabled" -> current.setEnable(false);
            case "external" -> when(externalAccounts.isExternallyManaged(ID)).thenReturn(true);
            case "unknown" -> email = "unknown@example.com";
            default -> throw new AssertionError(condition);
        }
        users.updateById(current);
        service.sendCode(email, "127.0.0.1");
        verifyNoInteractions(delivery);
    }

    private EmailLoginRequest deliveredCode() {
        when(registration.resolveExpireMinutes(any())).thenReturn(10);
        service.sendCode(EMAIL, "127.0.0.1");
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(delivery).sendCode(eq(EMAIL), code.capture(), eq(10), eq(MailTemplateType.LOGIN_CODE));
        EmailLoginRequest request = new EmailLoginRequest();
        request.setUsername(EMAIL);
        request.setCode(code.getValue());
        return request;
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan(basePackageClasses = UserMapper.class)
    @Import({DataSourceBeanPostProcessor.class, MyDatabaseIdProvider.class, EmailLoginService.class,
            AccountEmailCodeService.class, EmailCodeEngine.class, VerificationCodeHasher.class,
            UserAccountIdentifierService.class})
    static class TestApplication {

    }

}