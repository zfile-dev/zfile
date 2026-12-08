package im.zhaojun.zfile.module.sso.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.config.ZFileProperties;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.ErrorPageBizException;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.user.service.ExternalAccountPolicy;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import java.util.function.Consumer;
import java.util.stream.Stream;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.sso.model.credential.SsoCredentialPurpose;
import im.zhaojun.zfile.module.sso.model.credential.SsoTestCredential;
import im.zhaojun.zfile.module.sso.model.response.SsoTestResult;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.user.model.request.UserLoginRequest;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.NullSource;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import im.zhaojun.zfile.module.sso.model.entity.SsoConfig;
import im.zhaojun.zfile.module.sso.model.entity.UserSsoBinding;
import im.zhaojun.zfile.module.sso.model.enums.SsoAuthorizationIntent;
import im.zhaojun.zfile.module.sso.model.enums.SsoProtocolType;
import im.zhaojun.zfile.module.sso.model.enums.SsoUnboundPolicy;
import im.zhaojun.zfile.module.sso.model.identity.ExternalIdentity;
import im.zhaojun.zfile.module.sso.model.transaction.SsoAuthorizationTransaction;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.request.PasskeyLoginRequest;
import im.zhaojun.zfile.module.user.model.result.PasskeyAssertionOptionsResult;
import im.zhaojun.zfile.module.user.service.UserQueryService;
import im.zhaojun.zfile.module.user.service.UserQueryService;
import im.zhaojun.zfile.module.user.service.login.LoginService;
import im.zhaojun.zfile.module.user.service.login.PasskeyLoginService;
import im.zhaojun.zfile.module.user.service.login.PasswordTransferCryptoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("SSO 编排服务测试")
class SsoServiceTest {

    private static final BizException EXTERNALLY_MANAGED = new BizException(ErrorCode.BIZ_FORBIDDEN);

    @Mock private SsoQueryService ssoQueryService;

    @Mock private SystemConfigService systemConfigService;

    @Mock private SsoAuthorizationTransactionService authorizationTransactionService;

    @Mock private ExternalIdentityServiceRegistry identityServiceRegistry;

    @Mock private UserSsoBindingService userSsoBindingService;

    @Mock private SsoLoginFlowService loginFlowService;

    @Mock private UserQueryService userQueryService;

    @Mock private LoginService loginService;

    @Mock private PasskeyLoginService passkeyLoginService;

    @Mock private PasswordTransferCryptoService passwordTransferCryptoService;

    @Mock private AuditLogService auditLogService;

    @Mock private ZFileProperties zFileProperties;

    @Mock private SsoOneTimeCredentialService oneTimeCredentialService;

    @Mock private ExternalIdentityService identityService;

    @Mock private ExternalAccountPolicy externalAccountPolicy;

    @InjectMocks
    private SsoService ssoService;

    private SsoConfig config;

    private SsoAuthorizationTransaction transaction;

    private ExternalIdentity identity;

    @BeforeEach
    void setUp() {
        config = new SsoConfig();
        config.setId(1);
        config.setProvider("github");
        config.setName("GitHub");
        config.setEnabled(true);
        config.setIdentityConfigConfirmed(true);
        config.setProtocolType(SsoProtocolType.OAUTH2);
        config.setUnboundPolicy(SsoUnboundPolicy.BIND_ONLY);
        config.setAuthUrl("https://idp.example.com/authorize");
        config.setClientId("client-id");
        config.setScope("openid");
        transaction = new SsoAuthorizationTransaction("state", 1, "github",
                SsoAuthorizationIntent.LOGIN, null, "verifier", null, Instant.now().plusSeconds(300));
        identity = new ExternalIdentity(1, "github", SsoProtocolType.OAUTH2, null,
                "external-id-1", "admin", "admin@example.com", "Admin", null);
    }

    @Nested
    @DisplayName("回调身份匹配")
    class CallbackTest {

        @Test
        @DisplayName("第三方用户名和邮箱等于管理员信息时未绑定仍只进入绑定流程")
        void callback_unboundMutableFieldsMatchAdmin_shouldRequireBinding() {
            mockIdentityAuthentication();
            when(userSsoBindingService.findVerified(identity)).thenReturn(null);
            when(loginFlowService.createBindingRequiredCallbackCode(identity)).thenReturn("bind-code");
            when(systemConfigService.getFrontDomain()).thenReturn("https://front.example.com");
            when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://backend.example.com");

            String redirect = ssoService.callbackHandler("github", "code", "state");

            assertEquals("https://front.example.com/sso?code=bind-code", redirect);
            verifyNoInteractions(userQueryService);
            verify(loginFlowService, never()).createLoginCallbackCode(any(), any(), any());
        }

        @Test
        @DisplayName("已绑定但本地用户禁用时拒绝登录")
        void callback_boundDisabledUser_shouldReject() {
            mockIdentityAuthentication();
            UserSsoBinding binding = new UserSsoBinding();
            binding.setId(5);
            binding.setUserId(10);
            when(userSsoBindingService.findVerified(identity)).thenReturn(binding);
            User user = new User();
            user.setId(10);
            user.setEnable(false);
            when(userQueryService.getById(10)).thenReturn(user);

            assertThrows(ErrorPageBizException.class,
                    () -> ssoService.callbackHandler("github", "code", "state"));
            verify(loginFlowService, never()).createLoginCallbackCode(any(), any(), any());
        }

        @Test
        @DisplayName("演示站拒绝 JIT 自动创建用户")
        void callback_demoSiteJitCreate_shouldReject() {
            config.setUnboundPolicy(SsoUnboundPolicy.JIT_CREATE);
            mockIdentityAuthentication();
            when(userSsoBindingService.findVerified(identity)).thenReturn(null);
            when(zFileProperties.isDemoSite()).thenReturn(true);

            ErrorPageBizException exception = assertThrows(ErrorPageBizException.class,
                    () -> ssoService.callbackHandler("github", "code", "state"));

            assertEquals(ErrorCode.DEMO_SITE_DISABLE_OPERATOR.getCode(), exception.getCode());
            verify(userSsoBindingService, never()).jitCreate(any());
        }

        private void mockIdentityAuthentication() {
            when(authorizationTransactionService.consume("state", "github")).thenReturn(transaction);
            when(ssoQueryService.getProvider("github")).thenReturn(config);
            when(identityServiceRegistry.get(SsoProtocolType.OAUTH2)).thenReturn(identityService);
            when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://backend.example.com");
            when(identityService.authenticate(config, transaction, "code",
                    "https://backend.example.com/sso/github/login/callback")).thenReturn(identity);
        }

    }

    @Nested
    @DisplayName("当前用户安全验证")
    class StepUpTest {

        @Test
        @DisplayName("Passkey 认证选项限定为当前用户")
        void startPasskeyStepUp_currentUser_shouldUseUsername() {
            User user = enabledUser(10, "demo");
            PasskeyAssertionOptionsResult options = new PasskeyAssertionOptionsResult();
            when(userQueryService.getById(10)).thenReturn(user);
            when(passkeyLoginService.startAssertion("demo")).thenReturn(options);

            PasskeyAssertionOptionsResult result = ssoService.startPasskeyStepUp(10);

            assertSame(options, result);
        }

        @Test
        @DisplayName("Passkey 所属用户与当前会话不一致时拒绝解绑")
        void unbindWithPasskey_userMismatch_shouldReject() {
            PasskeyLoginRequest request = passkeyRequest();
            when(userQueryService.getById(10)).thenReturn(enabledUser(10, "demo"));
            when(passkeyLoginService.authenticateAssertion(request))
                    .thenReturn(new PasskeyLoginService.PasskeyAuthentication(
                            enabledUser(11, "other"), "credential-id"));

            BizException exception = assertThrows(BizException.class,
                    () -> ssoService.unbindWithPasskey(10, 5, request));

            assertEquals(ErrorCode.BIZ_PASSKEY_AUTH_FAILED.getCode(), exception.getCode());
            verify(userSsoBindingService, never()).unbind(any(), any());
        }

        @Test
        @DisplayName("Passkey 验证当前用户成功后允许解绑")
        void unbindWithPasskey_success_shouldUnbind() {
            PasskeyLoginRequest request = passkeyRequest();
            User user = enabledUser(10, "demo");
            when(userQueryService.getById(10)).thenReturn(user);
            when(passkeyLoginService.authenticateAssertion(request))
                    .thenReturn(new PasskeyLoginService.PasskeyAuthentication(user, "credential-id"));

            ssoService.unbindWithPasskey(10, 5, request);

            verify(userSsoBindingService).unbind(10, 5);
        }

        @Test
        @DisplayName("Passkey 验证当前用户成功后允许发起绑定")
        void startBindingWithPasskey_success_shouldCreateBindingTransaction() {
            PasskeyLoginRequest request = passkeyRequest();
            User user = enabledUser(10, "demo");
            SsoAuthorizationTransaction bindingTransaction = new SsoAuthorizationTransaction(
                    "bind-state", 1, "github", SsoAuthorizationIntent.BIND, 10,
                    "verifier", null, Instant.now().plusSeconds(300));
            when(userQueryService.getById(10)).thenReturn(user);
            when(passkeyLoginService.authenticateAssertion(request))
                    .thenReturn(new PasskeyLoginService.PasskeyAuthentication(user, "credential-id"));
            when(ssoQueryService.getProvider("github")).thenReturn(config);
            when(authorizationTransactionService.create(config, SsoAuthorizationIntent.BIND, 10))
                    .thenReturn(bindingTransaction);
            when(authorizationTransactionService.createCodeChallenge("verifier")).thenReturn("challenge");
            when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://zfile.example.com");

            String url = ssoService.startBindingWithPasskey("github", 10, request);

            assertTrue(url.startsWith("https://idp.example.com/authorize?"));
            verify(authorizationTransactionService).create(config, SsoAuthorizationIntent.BIND, 10);
        }

        static Stream<Arguments> stepUpEntries() {
            return Stream.of(
                    entry("startPasskeyStepUp", service -> service.startPasskeyStepUp(10)),
                    entry("startBinding", service -> service.startBinding("github", 10, new UserLoginRequest())),
                    entry("startBindingWithPasskey",
                            service -> service.startBindingWithPasskey("github", 10, new PasskeyLoginRequest())),
                    entry("unbind", service -> service.unbind(10, 5, new UserLoginRequest())),
                    entry("unbindWithPasskey", service -> service.unbindWithPasskey(10, 5, new PasskeyLoginRequest())));
        }

        private static Arguments entry(String name, Consumer<SsoService> call) {
            return Arguments.of(Named.of(name, call));
        }

        @ParameterizedTest
        @MethodSource("stepUpEntries")
        @DisplayName("外部目录管理的用户发起 SSO 绑定或解绑的安全验证时，在读取用户和校验凭证之前被拒绝")
        void stepUp_externallyManaged_rejectedBeforeUserLookup(Consumer<SsoService> call) {
            doThrow(EXTERNALLY_MANAGED).when(externalAccountPolicy).requireLocallyManaged(10);

            BizException exception = assertThrows(BizException.class, () -> call.accept(ssoService));

            assertSame(EXTERNALLY_MANAGED, exception);
            verifyNoInteractions(userQueryService, loginService, passkeyLoginService,
                    authorizationTransactionService, userSsoBindingService);
        }

    }

    @Nested
    @DisplayName("发起授权")
    class StartAuthorizationTest {

        @Test
        @DisplayName("OAuth2 登录授权地址携带 PKCE 参数且不含 nonce")
        void startLogin_oauth2_buildsAuthorizationUrlWithPkce() {
            stubAuthorizationRequest(SsoAuthorizationIntent.LOGIN, null);

            String url = ssoService.startLogin("github");

            assertTrue(url.startsWith("https://idp.example.com/authorize?"));
            assertEquals(Map.of(
                    "response_type", "code",
                    "client_id", "client-id",
                    "redirect_uri", "https://zfile.example.com/sso/github/login/callback",
                    "state", "state",
                    "scope", "openid",
                    "code_challenge", "challenge",
                    "code_challenge_method", "S256"), queryOf(url));
        }

        @Test
        @DisplayName("OIDC 授权地址额外携带事务 nonce")
        void startLogin_oidc_includesNonce() {
            config.setProtocolType(SsoProtocolType.OIDC);
            transaction = new SsoAuthorizationTransaction("state", 1, "github",
                    SsoAuthorizationIntent.LOGIN, null, "verifier", "nonce-1", Instant.now().plusSeconds(300));
            stubAuthorizationRequest(SsoAuthorizationIntent.LOGIN, null);

            Map<String, String> query = queryOf(ssoService.startLogin("github"));

            assertEquals("nonce-1", query.get("nonce"));
            assertEquals("challenge", query.get("code_challenge"));
        }

        @Test
        @DisplayName("企业微信授权地址使用扫码登录端点且不带 PKCE")
        void startLogin_wework_buildsQrConnectUrl() {
            config.setProtocolType(SsoProtocolType.WEWORK);
            config.setWeworkCorpId("corp-1");
            config.setWeworkAgentId("agent-1");
            when(ssoQueryService.getProvider("github")).thenReturn(config);
            when(authorizationTransactionService.create(config, SsoAuthorizationIntent.LOGIN, null))
                    .thenReturn(transaction);
            when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://zfile.example.com");

            String url = ssoService.startLogin("github");

            assertTrue(url.startsWith("https://open.work.weixin.qq.com/wwopen/sso/qrConnect?"));
            assertTrue(url.endsWith("#wechat_redirect"));
            assertEquals(Map.of(
                    "appid", "corp-1",
                    "agentid", "agent-1",
                    "redirect_uri", "https://zfile.example.com/sso/github/login/callback",
                    "response_type", "code",
                    "state", "state"), queryOf(url));
            verify(authorizationTransactionService, never()).createCodeChallenge(any());
        }

        @Test
        @DisplayName("服务商不存在时返回错误页异常且不创建事务")
        void startLogin_unknownProvider_rejected() {
            when(ssoQueryService.getProvider("github")).thenReturn(null);

            ErrorPageBizException exception = assertThrows(ErrorPageBizException.class,
                    () -> ssoService.startLogin("github"));

            assertTrue(exception.getMessage().contains("github"));
            verifyNoInteractions(authorizationTransactionService);
        }

        @Test
        @DisplayName("服务商被禁用时拒绝发起登录")
        void startLogin_disabledProvider_rejected() {
            config.setEnabled(false);
            when(ssoQueryService.getProvider("github")).thenReturn(config);

            ErrorPageBizException exception = assertThrows(ErrorPageBizException.class,
                    () -> ssoService.startLogin("github"));

            assertEquals(ErrorCode.BIZ_SSO_PROVIDER_DISABLED.getCode(), exception.getCode());
            verifyNoInteractions(authorizationTransactionService);
        }

        @Test
        @DisplayName("身份配置未确认时拒绝发起登录")
        void startLogin_unconfirmedIdentityConfig_rejected() {
            config.setIdentityConfigConfirmed(false);
            when(ssoQueryService.getProvider("github")).thenReturn(config);

            ErrorPageBizException exception = assertThrows(ErrorPageBizException.class,
                    () -> ssoService.startLogin("github"));

            assertEquals(ErrorCode.BIZ_SSO_CONFIG_UNCONFIRMED.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("协议类型缺失时视为身份配置未确认")
        void startLogin_missingProtocolType_rejected() {
            config.setProtocolType(null);
            when(ssoQueryService.getProvider("github")).thenReturn(config);

            ErrorPageBizException exception = assertThrows(ErrorPageBizException.class,
                    () -> ssoService.startLogin("github"));

            assertEquals(ErrorCode.BIZ_SSO_CONFIG_UNCONFIRMED.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("测试登录按配置 ID 选择配置并创建 TEST 事务")
        void startTestLogin_existingConfig_createsTestTransaction() {
            SsoConfig other = new SsoConfig();
            other.setId(2);
            other.setProvider("other");
            when(ssoQueryService.list()).thenReturn(List.of(other, config));
            stubAuthorizationRequest(SsoAuthorizationIntent.TEST, null);

            String url = ssoService.startTestLogin(1);

            assertEquals("state", queryOf(url).get("state"));
            verify(authorizationTransactionService).create(config, SsoAuthorizationIntent.TEST, null);
        }

        @Test
        @DisplayName("测试登录的配置 ID 不存在时返回错误页异常")
        void startTestLogin_unknownConfig_rejected() {
            when(ssoQueryService.list()).thenReturn(List.of(config));

            ErrorPageBizException exception = assertThrows(ErrorPageBizException.class,
                    () -> ssoService.startTestLogin(99));

            assertEquals("SSO 配置不存在", exception.getMessage());
            verifyNoInteractions(authorizationTransactionService);
        }

        @Test
        @DisplayName("密码验证通过后以当前用户创建 BIND 事务，并使用服务端用户名和解密后的密码验证")
        void startBinding_passwordStepUp_verifiesAsCurrentUser() {
            User user = enabledUser(10, "demo");
            when(userQueryService.getById(10)).thenReturn(user);
            when(passwordTransferCryptoService.decryptIfEncrypted("cipher")).thenReturn("plain");
            transaction = new SsoAuthorizationTransaction("state", 1, "github",
                    SsoAuthorizationIntent.BIND, 10, "verifier", null, Instant.now().plusSeconds(300));
            stubAuthorizationRequest(SsoAuthorizationIntent.BIND, 10);
            UserLoginRequest request = new UserLoginRequest();
            request.setUsername("attacker-chosen");
            request.setPassword("cipher");

            ssoService.startBinding("github", 10, request);

            assertEquals("demo", request.getUsername());
            assertEquals("plain", request.getPassword());
            verify(loginService).authenticate(request);
        }

        @Test
        @DisplayName("密码验证失败时不创建绑定事务")
        void startBinding_stepUpFails_noTransaction() {
            when(userQueryService.getById(10)).thenReturn(enabledUser(10, "demo"));
            when(passwordTransferCryptoService.decryptIfEncrypted("bad")).thenReturn("bad");
            UserLoginRequest request = new UserLoginRequest();
            request.setPassword("bad");
            when(loginService.authenticate(request)).thenThrow(new BizException(ErrorCode.BIZ_USER_DISABLED));

            assertThrows(BizException.class, () -> ssoService.startBinding("github", 10, request));

            verifyNoInteractions(authorizationTransactionService);
        }

        @Test
        @DisplayName("当前用户不存在时安全验证直接拒绝")
        void startBinding_missingUser_rejectedBeforeVerification() {
            when(userQueryService.getById(10)).thenReturn(null);

            BizException exception = assertThrows(BizException.class,
                    () -> ssoService.startBinding("github", 10, new UserLoginRequest()));

            assertEquals(ErrorCode.BIZ_USER_DISABLED.getCode(), exception.getCode());
            verifyNoInteractions(loginService, authorizationTransactionService);
        }

        @Test
        @DisplayName("当前用户被禁用时不能发起 Passkey 安全验证")
        void startPasskeyStepUp_disabledUser_rejected() {
            User user = enabledUser(10, "demo");
            user.setEnable(false);
            when(userQueryService.getById(10)).thenReturn(user);

            BizException exception = assertThrows(BizException.class, () -> ssoService.startPasskeyStepUp(10));

            assertEquals(ErrorCode.BIZ_USER_DISABLED.getCode(), exception.getCode());
            verifyNoInteractions(passkeyLoginService);
        }

        @Test
        @DisplayName("密码验证通过后才解绑自己的外部账号")
        void unbind_passwordStepUp_unbindsAfterVerification() {
            when(userQueryService.getById(10)).thenReturn(enabledUser(10, "demo"));
            when(passwordTransferCryptoService.decryptIfEncrypted(null)).thenReturn(null);
            UserLoginRequest request = new UserLoginRequest();

            ssoService.unbind(10, 5, request);

            verify(loginService).authenticate(request);
            verify(userSsoBindingService).unbind(10, 5);
        }

        private void stubAuthorizationRequest(SsoAuthorizationIntent intent, Integer targetUserId) {
            when(ssoQueryService.getProvider("github")).thenReturn(config);
            when(authorizationTransactionService.create(config, intent, targetUserId)).thenReturn(transaction);
            when(authorizationTransactionService.createCodeChallenge("verifier")).thenReturn("challenge");
            when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://zfile.example.com");
        }

        private Map<String, String> queryOf(String url) {
            Map<String, String> query = new java.util.LinkedHashMap<>();
            UriComponentsBuilder.fromUriString(url.replace("#wechat_redirect", "")).build().getQueryParams()
                    .forEach((key, values) -> query.put(key, UriUtils.decode(values.get(0), StandardCharsets.UTF_8)));
            return query;
        }

    }

    @Nested
    @DisplayName("回调分支")
    class CallbackBranchTest {

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "  "})
        @DisplayName("授权码为空时拒绝回调且不消费授权事务")
        void callback_blankCode_rejectedWithoutConsumingTransaction(String code) {
            ErrorPageBizException exception = assertThrows(ErrorPageBizException.class,
                    () -> ssoService.callbackHandler("github", code, "state"));

            assertEquals(ErrorCode.BIZ_SSO_AUTH_TRANSACTION_INVALID.getCode(), exception.getCode());
            verifyNoInteractions(authorizationTransactionService, auditLogService);
        }

        @Test
        @DisplayName("事务绑定的配置与回调服务商当前配置不一致时拒绝")
        void callback_transactionConfigMismatch_rejected() {
            config.setId(2);
            when(authorizationTransactionService.consume("state", "github")).thenReturn(transaction);
            when(ssoQueryService.getProvider("github")).thenReturn(config);

            ErrorPageBizException exception = assertThrows(ErrorPageBizException.class,
                    () -> ssoService.callbackHandler("github", "code", "state"));

            assertEquals(ErrorCode.BIZ_SSO_AUTH_TRANSACTION_INVALID.getCode(), exception.getCode());
            verifyNoInteractions(identityServiceRegistry);
        }

        @Test
        @DisplayName("授权事务无效时向外抛出且不写认证失败审计")
        void callback_invalidTransaction_propagates() {
            when(authorizationTransactionService.consume("state", "github"))
                    .thenThrow(new ErrorPageBizException(ErrorCode.BIZ_SSO_AUTH_TRANSACTION_INVALID));

            assertThrows(ErrorPageBizException.class, () -> ssoService.callbackHandler("github", "code", "state"));

            verifyNoInteractions(auditLogService, identityServiceRegistry);
        }

        @Test
        @DisplayName("测试登录回调保存一次性测试结果并跳转管理端测试页，不创建会话")
        void callback_testIntent_storesResultAndRedirectsToAdminPage() {
            transaction = new SsoAuthorizationTransaction("state", 1, "github",
                    SsoAuthorizationIntent.TEST, null, "verifier", null, Instant.now().plusSeconds(300));
            SsoTestResult testResult = new SsoTestResult(identity, null, Map.of());
            stubCallbackLookup();
            when(identityService.authenticateDebug(config, transaction, "code",
                    "https://backend.example.com/sso/github/login/callback")).thenReturn(testResult);
            when(oneTimeCredentialService.create(eq(SsoCredentialPurpose.TEST_RESULT),
                    eq(new SsoTestCredential(testResult)), eq(120L))).thenReturn("test-code");
            when(systemConfigService.getFrontDomain()).thenReturn("https://front.example.com");

            String redirect = ssoService.callbackHandler("github", "code", "state");

            assertEquals("https://front.example.com/admin/sso?testCode=test-code", redirect);
            verifyNoInteractions(userSsoBindingService, loginFlowService);
        }

        @Test
        @DisplayName("未配置前端域名时回调跳转使用后端地址")
        void callback_noFrontDomain_redirectsToBackendAddress() {
            stubCallbackAuthentication();
            when(userSsoBindingService.findVerified(identity)).thenReturn(null);
            when(loginFlowService.createBindingRequiredCallbackCode(identity)).thenReturn("bind-code");
            when(systemConfigService.getFrontDomain()).thenReturn(" ");

            String redirect = ssoService.callbackHandler("github", "code", "state");

            assertEquals("https://backend.example.com/sso?code=bind-code", redirect);
        }

        @Test
        @DisplayName("已绑定且用户启用时刷新外部资料并签发登录回调码")
        void callback_boundEnabledUser_updatesProfileAndIssuesLoginCode() {
            stubCallbackAuthentication();
            UserSsoBinding binding = new UserSsoBinding();
            binding.setId(5);
            binding.setUserId(10);
            when(userSsoBindingService.findVerified(identity)).thenReturn(binding);
            when(userQueryService.getById(10)).thenReturn(enabledUser(10, "demo"));
            when(loginFlowService.createLoginCallbackCode(10, 1, 5)).thenReturn("login-code");
            when(systemConfigService.getFrontDomain()).thenReturn("https://front.example.com");

            String redirect = ssoService.callbackHandler("github", "code", "state");

            assertEquals("https://front.example.com/sso?code=login-code", redirect);
            verify(userSsoBindingService).updateLoginInfo(binding, identity);
        }

        @Test
        @DisplayName("已绑定的本地用户不存在时拒绝登录且不更新资料")
        void callback_boundMissingUser_rejected() {
            stubCallbackAuthentication();
            UserSsoBinding binding = new UserSsoBinding();
            binding.setId(5);
            binding.setUserId(10);
            when(userSsoBindingService.findVerified(identity)).thenReturn(binding);
            when(userQueryService.getById(10)).thenReturn(null);

            ErrorPageBizException exception = assertThrows(ErrorPageBizException.class,
                    () -> ssoService.callbackHandler("github", "code", "state"));

            assertEquals(ErrorCode.BIZ_USER_DISABLED.getCode(), exception.getCode());
            verify(userSsoBindingService, never()).updateLoginInfo(any(), any());
        }

        @Test
        @DisplayName("未绑定且策略为拒绝时返回未绑定错误")
        void callback_unboundRejectPolicy_rejected() {
            config.setUnboundPolicy(SsoUnboundPolicy.REJECT);
            stubCallbackAuthentication();
            when(userSsoBindingService.findVerified(identity)).thenReturn(null);

            ErrorPageBizException exception = assertThrows(ErrorPageBizException.class,
                    () -> ssoService.callbackHandler("github", "code", "state"));

            assertEquals(ErrorCode.BIZ_SSO_UNBOUND_REJECTED.getCode(), exception.getCode());
            verifyNoInteractions(loginFlowService);
        }

        @Test
        @DisplayName("未绑定且策略未设置时按拒绝处理")
        void callback_unboundNullPolicy_rejected() {
            config.setUnboundPolicy(null);
            stubCallbackAuthentication();
            when(userSsoBindingService.findVerified(identity)).thenReturn(null);

            ErrorPageBizException exception = assertThrows(ErrorPageBizException.class,
                    () -> ssoService.callbackHandler("github", "code", "state"));

            assertEquals(ErrorCode.BIZ_SSO_UNBOUND_REJECTED.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("JIT 策略创建用户后用新用户和新绑定签发登录回调码")
        void callback_unboundJitPolicy_createsUserAndIssuesLoginCode() {
            config.setUnboundPolicy(SsoUnboundPolicy.JIT_CREATE);
            stubCallbackAuthentication();
            UserSsoBinding created = new UserSsoBinding();
            created.setId(8);
            when(userSsoBindingService.findVerified(identity)).thenReturn(null);
            when(zFileProperties.isDemoSite()).thenReturn(false);
            when(userSsoBindingService.jitCreate(identity))
                    .thenReturn(new UserSsoBindingTransactionService.JitCreateResult(20, created));
            when(loginFlowService.createLoginCallbackCode(20, 1, 8)).thenReturn("jit-code");
            when(systemConfigService.getFrontDomain()).thenReturn("https://front.example.com");

            assertEquals("https://front.example.com/sso?code=jit-code",
                    ssoService.callbackHandler("github", "code", "state"));
        }

        @Test
        @DisplayName("回调失败时写入脱敏的认证失败审计并保留原异常")
        void callback_failure_auditsSanitizedMessageAndRethrows() {
            stubCallbackAuthentication();
            when(userSsoBindingService.findVerified(identity))
                    .thenThrow(new IllegalStateException("token=secret-value failure"));

            IllegalStateException exception = assertThrows(IllegalStateException.class,
                    () -> ssoService.callbackHandler("github", "code", "state"));

            assertEquals("token=secret-value failure", exception.getMessage());
            verify(auditLogService).fail(eq(AuditLogActionEnum.LOGIN_FAIL), eq("SSO"), eq(1), eq("github"),
                    eq("SSO 外部身份认证失败"), argThat(detail -> detail.toString().contains("stage=CALLBACK")
                            && detail.toString().contains("method=SSO")
                            && !detail.toString().contains("secret-value")));
        }

        @Test
        @DisplayName("异常无消息时审计使用异常类型名")
        void callback_failureWithoutMessage_auditsExceptionType() {
            stubCallbackAuthentication();
            when(userSsoBindingService.findVerified(identity)).thenThrow(new IllegalStateException());

            assertThrows(IllegalStateException.class, () -> ssoService.callbackHandler("github", "code", "state"));

            verify(auditLogService).fail(eq(AuditLogActionEnum.LOGIN_FAIL), eq("SSO"), eq(1), eq("github"),
                    eq("SSO 外部身份认证失败"), argThat(detail -> detail.toString().contains("IllegalStateException")));
        }

        private void stubCallbackAuthentication() {
            stubCallbackLookup();
            when(identityService.authenticate(config, transaction, "code",
                    "https://backend.example.com/sso/github/login/callback")).thenReturn(identity);
        }

        private void stubCallbackLookup() {
            when(authorizationTransactionService.consume("state", "github")).thenReturn(transaction);
            when(ssoQueryService.getProvider("github")).thenReturn(config);
            when(identityServiceRegistry.get(SsoProtocolType.OAUTH2)).thenReturn(identityService);
            when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://backend.example.com");
        }

    }

    @Nested
    @DisplayName("主动绑定回调")
    class ActiveBindingCallbackTest {

        @BeforeEach
        void setUpBinding() {
            transaction = new SsoAuthorizationTransaction("state", 1, "github",
                    SsoAuthorizationIntent.BIND, 10, "verifier", null, Instant.now().plusSeconds(300));
            when(authorizationTransactionService.consume("state", "github")).thenReturn(transaction);
            when(ssoQueryService.getProvider("github")).thenReturn(config);
            when(identityServiceRegistry.get(SsoProtocolType.OAUTH2)).thenReturn(identityService);
            when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://backend.example.com");
            when(identityService.authenticate(config, transaction, "code",
                    "https://backend.example.com/sso/github/login/callback")).thenReturn(identity);
        }

        @Test
        @DisplayName("新外部身份绑定到事务发起用户并签发绑定成功回调码")
        void callback_bindIntent_bindsToTransactionUser() {
            when(userQueryService.getById(10)).thenReturn(enabledUser(10, "demo"));
            when(userSsoBindingService.findVerified(identity)).thenReturn(null);
            when(loginFlowService.createBindingSuccessCallbackCode("github")).thenReturn("bound-code");
            when(systemConfigService.getFrontDomain()).thenReturn("https://front.example.com");

            String redirect = ssoService.callbackHandler("github", "code", "state");

            assertEquals("https://front.example.com/sso?code=bound-code", redirect);
            verify(userSsoBindingService).bind(10, identity, "USER_ACTIVE");
            verify(loginFlowService, never()).createLoginCallbackCode(any(), any(), any());
        }

        @Test
        @DisplayName("外部身份已绑定当前用户时幂等成功且不重复绑定")
        void callback_bindIntent_alreadyBoundToSameUser_idempotent() {
            UserSsoBinding existing = new UserSsoBinding();
            existing.setUserId(10);
            when(userQueryService.getById(10)).thenReturn(enabledUser(10, "demo"));
            when(userSsoBindingService.findVerified(identity)).thenReturn(existing);
            when(loginFlowService.createBindingSuccessCallbackCode("github")).thenReturn("bound-code");
            when(systemConfigService.getFrontDomain()).thenReturn("https://front.example.com");

            ssoService.callbackHandler("github", "code", "state");

            verify(userSsoBindingService, never()).bind(any(), any(), any());
        }

        @Test
        @DisplayName("外部身份已绑定其他用户时拒绝并写失败审计")
        void callback_bindIntent_boundToOtherUser_conflict() {
            UserSsoBinding existing = new UserSsoBinding();
            existing.setUserId(11);
            when(userQueryService.getById(10)).thenReturn(enabledUser(10, "demo"));
            when(userSsoBindingService.findVerified(identity)).thenReturn(existing);

            ErrorPageBizException exception = assertThrows(ErrorPageBizException.class,
                    () -> ssoService.callbackHandler("github", "code", "state"));

            assertEquals(ErrorCode.BIZ_SSO_BINDING_CONFLICT.getCode(), exception.getCode());
            verify(userSsoBindingService, never()).bind(any(), any(), any());
            verify(auditLogService).fail(eq(AuditLogActionEnum.LOGIN_FAIL), eq("SSO"), eq(1), eq("github"),
                    any(), any());
        }

        @Test
        @DisplayName("事务发起用户已被禁用或删除时拒绝绑定")
        void callback_bindIntent_targetUserDisabled_rejected() {
            when(userQueryService.getById(10)).thenReturn(null);

            ErrorPageBizException exception = assertThrows(ErrorPageBizException.class,
                    () -> ssoService.callbackHandler("github", "code", "state"));

            assertEquals(ErrorCode.BIZ_USER_DISABLED.getCode(), exception.getCode());
            verifyNoInteractions(userSsoBindingService);
        }

        @Test
        @DisplayName("演示站不允许新增绑定")
        void callback_bindIntent_demoSite_rejected() {
            when(userQueryService.getById(10)).thenReturn(enabledUser(10, "demo"));
            when(userSsoBindingService.findVerified(identity)).thenReturn(null);
            when(zFileProperties.isDemoSite()).thenReturn(true);

            ErrorPageBizException exception = assertThrows(ErrorPageBizException.class,
                    () -> ssoService.callbackHandler("github", "code", "state"));

            assertEquals(ErrorCode.DEMO_SITE_DISABLE_OPERATOR.getCode(), exception.getCode());
            verify(userSsoBindingService, never()).bind(any(), any(), any());
        }

    }

    @Nested
    @DisplayName("测试结果兑换")
    class ExchangeTestResultTest {

        @Test
        @DisplayName("凭证有效时返回保存的测试结果")
        void exchangeTestResult_validCode_returnsResult() {
            SsoTestResult testResult = new SsoTestResult(identity, null, Map.of());
            when(oneTimeCredentialService.consume("code", SsoCredentialPurpose.TEST_RESULT, SsoTestCredential.class))
                    .thenReturn(new SsoTestCredential(testResult));

            assertSame(testResult, ssoService.exchangeTestResult("code"));
        }

        @Test
        @DisplayName("凭证无效或已被兑换时拒绝")
        void exchangeTestResult_missingCredential_rejected() {
            when(oneTimeCredentialService.consume("code", SsoCredentialPurpose.TEST_RESULT, SsoTestCredential.class))
                    .thenReturn(null);

            BizException exception = assertThrows(BizException.class, () -> ssoService.exchangeTestResult("code"));

            assertEquals(ErrorCode.BIZ_SSO_AUTH_TRANSACTION_INVALID.getCode(), exception.getCode());
        }

    }

    private User enabledUser(Integer id, String username) {
        User user = new User();
        user.setId(id);
        user.setUsername(username);
        user.setEnable(true);
        return user;
    }

    private PasskeyLoginRequest passkeyRequest() {
        PasskeyLoginRequest request = new PasskeyLoginRequest();
        request.setChallenge("challenge");
        request.setCredentialJson("{}");
        return request;
    }

}