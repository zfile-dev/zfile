package im.zhaojun.zfile.module.sso.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.sso.model.entity.SsoConfig;
import im.zhaojun.zfile.module.sso.model.entity.UserSsoBinding;
import im.zhaojun.zfile.module.sso.model.enums.SsoExchangeAction;
import im.zhaojun.zfile.module.sso.model.enums.SsoProtocolType;
import im.zhaojun.zfile.module.sso.model.identity.ExternalIdentity;
import im.zhaojun.zfile.module.sso.model.request.SsoBindingConfirmRequest;
import im.zhaojun.zfile.module.sso.model.request.SsoPasskeyBindingConfirmRequest;
import im.zhaojun.zfile.module.sso.model.request.SsoSecondFactorRequest;
import im.zhaojun.zfile.module.sso.model.response.SsoExchangeResponse;
import im.zhaojun.zfile.module.user.constant.LoginType;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.entity.User2FA;
import im.zhaojun.zfile.module.user.model.request.PasskeyLoginRequest;
import im.zhaojun.zfile.module.user.model.request.UserLoginRequest;
import im.zhaojun.zfile.module.user.model.result.LoginResult;
import im.zhaojun.zfile.module.user.service.LocalAccountPolicy;
import im.zhaojun.zfile.module.user.service.User2FAService;
import im.zhaojun.zfile.module.user.service.UserQueryService;
import im.zhaojun.zfile.module.user.service.UserQueryService;
import im.zhaojun.zfile.module.user.service.login.LoginService;
import im.zhaojun.zfile.module.user.service.login.LoginSecurityStateService;
import im.zhaojun.zfile.module.user.service.login.PasskeyLoginService;
import im.zhaojun.zfile.module.user.service.login.PasswordTransferCryptoService;
import im.zhaojun.zfile.module.user.service.login.SessionLoginSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("SSO 登录流程服务测试")
class SsoLoginFlowServiceTest {

    @Mock private SsoQueryService ssoQueryService;

    @Mock private UserSsoBindingService userSsoBindingService;


    @Mock private UserQueryService userQueryService;

    @Mock private User2FAService user2FAService;

    @Mock private LoginService loginService;

    @Mock private PasskeyLoginService passkeyLoginService;

    @Mock private LoginSecurityStateService loginSecurityStateService;

    @Mock private PasswordTransferCryptoService passwordTransferCryptoService;

    @Mock private SessionLoginSupport sessionLoginSupport;

    @Mock private AuditLogService auditLogService;

    @Mock private SystemConfigService systemConfigService;

    private SsoLoginFlowService service;

    @BeforeEach
    void setUp() {
        SsoOneTimeCredentialService credentialService = new SsoOneTimeCredentialService(
                Clock.fixed(Instant.parse("2026-07-10T00:00:00Z"), ZoneOffset.UTC));
        service = new SsoLoginFlowService(credentialService, ssoQueryService, userSsoBindingService,
                userQueryService, user2FAService, loginService, passkeyLoginService, loginSecurityStateService,
                passwordTransferCryptoService, sessionLoginSupport, auditLogService, new LocalAccountPolicy(),
                systemConfigService);
    }

    @Nested
    @DisplayName("已绑定身份登录")
    class BoundLoginTest {

        @Test
        @DisplayName("启用本地 2FA 时不能直接创建会话")
        void exchange_twoFactorEnabled_shouldRequireSecondFactor() {
            User user = enabledUser(10);
            when(userQueryService.getById(10)).thenReturn(user);
            stubTwoFactorSwitch(true);
            when(user2FAService.getByUserId(10)).thenReturn(enabledTwoFactor());
            when(userSsoBindingService.requireActiveBinding(5, 10, 1)).thenReturn(new UserSsoBinding());
            String code = service.createLoginCallbackCode(10, 1, 5);

            SsoExchangeResponse response = service.exchange(code);

            assertEquals(SsoExchangeAction.SECOND_FACTOR_REQUIRED, response.getAction());
            verify(sessionLoginSupport, never()).createLoginSession(any(), any(), any(), any());
        }

        @Test
        @DisplayName("全局双因素认证开关关闭时，已启用本地 2FA 的用户直接登录")
        void exchange_twoFactorSwitchOff_shouldLoginWithoutSecondFactor() {
            User user = enabledUser(10);
            when(userQueryService.getById(10)).thenReturn(user);
            stubTwoFactorSwitch(false);
            when(userSsoBindingService.requireActiveBinding(5, 10, 1)).thenReturn(new UserSsoBinding());
            String code = service.createLoginCallbackCode(10, 1, 5);

            SsoExchangeResponse response = service.exchange(code);

            assertEquals(SsoExchangeAction.LOGIN_SUCCESS, response.getAction());
            verifyNoInteractions(user2FAService);
        }

        @Test
        @DisplayName("禁用用户不能兑换 SSO 会话")
        void exchange_disabledUser_shouldReject() {
            User user = enabledUser(10);
            user.setEnable(false);
            when(userQueryService.getById(10)).thenReturn(user);
            String code = service.createLoginCallbackCode(10, 1, 5);

            BizException exception = assertThrows(BizException.class, () -> service.exchange(code));

            assertEquals(ErrorCode.BIZ_USER_DISABLED.getCode(), exception.getCode());
            verify(sessionLoginSupport, never()).createLoginSession(any(), any(), any(), any());
        }

        @Test
        @DisplayName("双因素验证码错误时可在凭证有效期内重试")
        void verifySecondFactor_invalidCode_shouldKeepCredentialForRetry() {
            User user = enabledUser(10);
            when(userQueryService.getById(10)).thenReturn(user);
            stubTwoFactorSwitch(true);
            when(user2FAService.getByUserId(10)).thenReturn(enabledTwoFactor());
            when(userSsoBindingService.requireActiveBinding(5, 10, 1)).thenReturn(new UserSsoBinding());
            String callbackCode = service.createLoginCallbackCode(10, 1, 5);
            SsoExchangeResponse exchange = service.exchange(callbackCode);

            doThrow(new BizException(ErrorCode.BIZ_2FA_CODE_ERROR))
                    .doNothing()
                    .when(user2FAService).checkCode("secret", "123456");
            SsoSecondFactorRequest request = new SsoSecondFactorRequest();
            request.setSecondFactorToken(exchange.getSecondFactorToken());
            request.setCode("123456");

            assertThrows(BizException.class, () -> service.verifySecondFactor(request));
            service.verifySecondFactor(request);
            assertThrows(BizException.class, () -> service.verifySecondFactor(request));

            verify(sessionLoginSupport, times(1)).createLoginSession(any(), any(), any(), any());
            verify(loginSecurityStateService, times(1)).onLoginFailure();
            verify(loginSecurityStateService, times(1)).onLoginSuccess();
        }

    }

    @Nested
    @DisplayName("首次绑定")
    class FirstBindingTest {

        @Test
        @DisplayName("本地认证失败时不创建绑定")
        void confirmBinding_loginFailed_shouldNotCreateBinding() {
            ExternalIdentity identity = new ExternalIdentity(1, "github", SsoProtocolType.OAUTH2,
                    null, "subject-1", "demo", null, null, null);
            when(ssoQueryService.getProvider("github")).thenReturn(confirmedConfig());
            String callbackCode = service.createBindingRequiredCallbackCode(identity);
            SsoExchangeResponse exchange = service.exchange(callbackCode);
            UserLoginRequest loginRequest = new UserLoginRequest();
            loginRequest.setUsername("demo");
            loginRequest.setPassword("bad-password");
            SsoBindingConfirmRequest request = new SsoBindingConfirmRequest();
            request.setBindingToken(exchange.getBindingToken());
            request.setLoginRequest(loginRequest);
            when(passwordTransferCryptoService.decryptIfEncrypted("bad-password")).thenReturn("bad-password");
            when(loginService.authenticate(loginRequest)).thenThrow(new BizException(ErrorCode.BIZ_LOGIN_ERROR));

            assertThrows(BizException.class, () -> service.confirmBinding(request));

            verify(userSsoBindingService, never()).bind(any(), any(), any());
        }

        @Test
        @DisplayName("Passkey 启用时绑定页面返回可用标记")
        void exchange_passkeyEnabled_shouldExposeAvailability() {
            ExternalIdentity identity = new ExternalIdentity(1, "github", SsoProtocolType.OAUTH2,
                    null, "subject-1", "demo", null, null, null);
            when(ssoQueryService.getProvider("github")).thenReturn(confirmedConfig());
            when(passkeyLoginService.isPasskeyEnabled()).thenReturn(true);
            String callbackCode = service.createBindingRequiredCallbackCode(identity);

            SsoExchangeResponse exchange = service.exchange(callbackCode);

            assertEquals(true, exchange.getPasskeyEnabled());
        }

        @Test
        @DisplayName("Passkey 验证成功后绑定对应本地用户并创建 SSO 会话")
        void confirmPasskeyBinding_success_shouldBindAndLogin() {
            ExternalIdentity identity = new ExternalIdentity(1, "github", SsoProtocolType.OAUTH2,
                    null, "subject-1", "demo", null, null, null);
            when(ssoQueryService.getProvider("github")).thenReturn(confirmedConfig());
            String callbackCode = service.createBindingRequiredCallbackCode(identity);
            SsoExchangeResponse exchange = service.exchange(callbackCode);

            PasskeyLoginRequest passkeyRequest = new PasskeyLoginRequest();
            passkeyRequest.setChallenge("challenge");
            passkeyRequest.setCredentialJson("{}");
            passkeyRequest.setSessionExpireMinutes(60);
            SsoPasskeyBindingConfirmRequest request = new SsoPasskeyBindingConfirmRequest();
            request.setBindingToken(exchange.getBindingToken());
            request.setPasskeyRequest(passkeyRequest);

            User user = enabledUser(10);
            UserSsoBinding binding = new UserSsoBinding();
            binding.setId(5);
            binding.setSsoConfigId(1);
            LoginResult loginResult = new LoginResult("token", false);
            when(passkeyLoginService.authenticateAssertion(passkeyRequest))
                    .thenReturn(new PasskeyLoginService.PasskeyAuthentication(user, "credential-id"));
            when(userSsoBindingService.bind(10, identity, "FIRST_LOGIN")).thenReturn(binding);
            when(sessionLoginSupport.createLoginSession(eq(10), eq(60), eq(LoginType.SSO), any()))
                    .thenReturn(loginResult);

            SsoExchangeResponse response = service.confirmPasskeyBinding(request);

            assertEquals(SsoExchangeAction.LOGIN_SUCCESS, response.getAction());
            assertEquals(loginResult, response.getLoginResult());
            verify(userSsoBindingService).markLogin(5);
        }

    }

    private void stubTwoFactorSwitch(boolean enabled) {
        SystemConfigDTO config = new SystemConfigDTO();
        config.setTwoFactorEnable(enabled);
        when(systemConfigService.getSystemConfig()).thenReturn(config);
    }

    private User2FA enabledTwoFactor() {
        User2FA user2FA = new User2FA();
        user2FA.setEnabled(true);
        user2FA.setSecret("secret");
        return user2FA;
    }

    private User enabledUser(Integer id) {
        User user = new User();
        user.setId(id);
        user.setUsername("demo");
        user.setEnable(true);
        return user;
    }

    private SsoConfig confirmedConfig() {
        SsoConfig config = new SsoConfig();
        config.setId(1);
        config.setProvider("github");
        config.setName("GitHub");
        config.setEnabled(true);
        config.setIdentityConfigConfirmed(true);
        return config;
    }

}