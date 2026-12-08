package im.zhaojun.zfile.module.user.service.login;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.user.model.entity.UserPasskey;
import im.zhaojun.zfile.module.user.model.result.PasskeyAssertionOptionsResult;
import im.zhaojun.zfile.module.user.service.ExternalAccountPolicy;
import im.zhaojun.zfile.testutil.WebAuthnTestAuthenticator;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.user.constant.LoginType;
import im.zhaojun.zfile.module.user.mapper.UserPasskeyMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.request.PasskeyLoginRequest;
import im.zhaojun.zfile.module.user.model.result.LoginResult;
import im.zhaojun.zfile.module.user.service.PasskeyRelyingPartyService;
import im.zhaojun.zfile.module.user.service.PasswordPolicyService;
import im.zhaojun.zfile.module.user.service.UserQueryService;
import im.zhaojun.zfile.module.user.service.UserAccountIdentifierService;
import im.zhaojun.zfile.module.user.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * PasskeyLoginService 单元测试
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Passkey 登录服务测试")
class PasskeyLoginServiceTest {

    private static final String ORIGIN = "https://example.com";

    private static final String RP_ID = "example.com";

    @Mock
    private UserPasskeyMapper userPasskeyMapper;

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private UserService userService;

    @Mock
    private UserAccountIdentifierService userAccountIdentifierService;

    @Mock
    private UserQueryService userQueryService;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private PasswordPolicyService passwordPolicyService;

    @Mock
    private SessionLoginSupport sessionLoginSupport;

    @Mock
    private ExternalAccountPolicy externalAccountPolicy;

    private SystemConfigDTO config;

    private PasskeyRelyingPartyService relyingPartyService;

    private PasskeyLoginService passkeyLoginService;

    private User testUser;

    @BeforeEach
    void setUp() {
        config = new SystemConfigDTO();
        config.setPasskeyEnable(true);
        config.setFrontDomain(ORIGIN);
        when(systemConfigService.getSystemConfig()).thenReturn(config);
        relyingPartyService = new PasskeyRelyingPartyService(systemConfigService, userPasskeyMapper, userQueryService);
        passkeyLoginService = new PasskeyLoginService(userPasskeyMapper, relyingPartyService, systemConfigService,
                userService, userAccountIdentifierService, auditLogService, passwordPolicyService, sessionLoginSupport,
                externalAccountPolicy);

        testUser = new User();
        testUser.setId(10);
        testUser.setUsername("testuser");
        testUser.setNickname("测试用户");
        testUser.setEnable(true);

        MockHttpServletRequest servletRequest = new MockHttpServletRequest();
        servletRequest.setRemoteAddr("127.0.0.1");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(servletRequest));
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> captureAuditFailDetail() {
        ArgumentCaptor<Object> detailCaptor = ArgumentCaptor.forClass(Object.class);
        verify(auditLogService).fail(eq(AuditLogActionEnum.LOGIN_FAIL), eq("USER"), isNull(),
                any(), eq("用户 Passkey 登录失败"), detailCaptor.capture());
        return (Map<String, Object>) detailCaptor.getValue();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> captureAuditSuccessDetail() {
        ArgumentCaptor<Object> detailCaptor = ArgumentCaptor.forClass(Object.class);
        verify(auditLogService).success(eq(AuditLogActionEnum.LOGIN_SUCCESS), eq("USER"), eq(10),
                eq("testuser"), eq("用户 Passkey 登录成功"), detailCaptor.capture());
        return (Map<String, Object>) detailCaptor.getValue();
    }

    /**
     * 存在已绑定 Passkey 也不能用于 Passkey 登录的账号状态。
     */
    enum UnusableAccount {

        MISSING,

        DISABLED,

        EXTERNALLY_MANAGED,

    }

    @Nested
    @DisplayName("checkPasskeyEnabled() 测试")
    class CheckPasskeyEnabledTest {

        @ParameterizedTest
        @NullSource
        @ValueSource(booleans = false)
        @DisplayName("Passkey 登录未启用或配置缺失时抛出异常")
        void checkPasskeyEnabled_notEnabled_shouldThrow(Boolean enable) {
            config.setPasskeyEnable(enable);

            BizException exception = assertThrows(BizException.class,
                    () -> passkeyLoginService.checkPasskeyEnabled());
            assertEquals("42100", exception.getCode());
        }

    }

    @Nested
    @DisplayName("startAssertion() 测试")
    class StartAssertionTest {

        @Test
        @DisplayName("用户无 Passkey 返回统一错误（防止用户枚举）")
        void startAssertion_noPasskey() {
            when(userService.getByUsername("testuser")).thenReturn(testUser);
            when(userPasskeyMapper.listByUserId(10)).thenReturn(Collections.emptyList());

            BizException exception = assertThrows(BizException.class,
                    () -> passkeyLoginService.startAssertion("testuser"));
            // 安全规范：统一返回认证失败，不暴露绑定状态
            assertEquals("42113", exception.getCode());
        }

    }

    @Nested
    @DisplayName("finishAssertion() 测试")
    class FinishAssertionTest {

        @Test
        @DisplayName("Challenge 无效抛出异常")
        void finishAssertion_invalidChallenge() {
            PasskeyLoginRequest request = new PasskeyLoginRequest();
            request.setChallenge("invalidChallenge");
            request.setCredentialJson("{\"id\":\"credential-raw-value\"}");

            BizException exception = assertThrows(BizException.class,
                    () -> passkeyLoginService.finishAssertion(request, null));
            assertEquals("42112", exception.getCode());
            Map<String, Object> detail = captureAuditFailDetail();
            assertEquals("PASSKEY", detail.get("method"));
            assertEquals("cred***alue", detail.get("credentialId"));
            assertFalse(detail.toString().contains("credential-raw-value"));
            verify(auditLogService).fail(eq(AuditLogActionEnum.LOGIN_FAIL), eq("USER"), isNull(),
                    eq("credential:cred***alue"), eq("用户 Passkey 登录失败"), any());
        }

    }

    @Nested
    @DisplayName("真实断言流程")
    class AssertionFlowTest {

        private WebAuthnTestAuthenticator authenticator;

        private UserPasskey storedPasskey;

        @BeforeEach
        void setUpFlow() {
            authenticator = new WebAuthnTestAuthenticator("credential-id-0001".getBytes());
            storedPasskey = new UserPasskey();
            storedPasskey.setUserId(10);
            storedPasskey.setCredentialId(authenticator.credentialIdBase64Url());
            storedPasskey.setPublicKeyCose(authenticator.publicKeyCose());
            storedPasskey.setSignCount(5L);
        }

        @Test
        @DisplayName("免用户名开始认证不返回允许凭证列表并缓存 Challenge")
        void startAssertionUserless_returnsOptionsWithoutAllowCredentials() {
            PasskeyAssertionOptionsResult result = passkeyLoginService.startAssertionUserless();

            assertEquals(RP_ID, result.getRpId());
            assertEquals(300000L, result.getTimeout());
            assertEquals("preferred", result.getUserVerification());
            assertNull(result.getAllowCredentials());
            assertTrue(relyingPartyService.getAndRemoveAssertionChallenge(result.getChallenge()).isPresent());
        }

        @Test
        @DisplayName("Passkey 未启用时不能开始认证")
        void startAssertionUserless_disabled_rejected() {
            config.setPasskeyEnable(false);

            BizException exception = assertThrows(BizException.class, () -> passkeyLoginService.startAssertionUserless());

            assertEquals(ErrorCode.BIZ_PASSKEY_DISABLED.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("指定用户名开始认证返回该用户的凭证及去空白后的传输方式")
        void startAssertion_returnsAllowCredentialsWithTransports() {
            storedPasskey.setTransports(" usb , ,internal");
            UserPasskey withoutTransports = new UserPasskey();
            withoutTransports.setUserId(10);
            withoutTransports.setCredentialId("second-credential");
            when(userService.getByUsername("testuser")).thenReturn(testUser);
            when(userQueryService.getIdByUsername("testuser")).thenReturn(10);
            when(userPasskeyMapper.listByUserId(10)).thenReturn(List.of(storedPasskey, withoutTransports));

            PasskeyAssertionOptionsResult result = passkeyLoginService.startAssertion("testuser");

            assertEquals(2, result.getAllowCredentials().size());
            PasskeyAssertionOptionsResult.AllowCredential first = result.getAllowCredentials().get(0);
            assertEquals(authenticator.credentialIdBase64Url(), first.getId());
            assertEquals("public-key", first.getType());
            assertEquals(List.of("usb", "internal"), first.getTransports());
            assertEquals(List.of(), result.getAllowCredentials().get(1).getTransports());
            assertTrue(relyingPartyService.getAndRemoveAssertionChallenge(result.getChallenge()).isPresent());
        }

        @ParameterizedTest(name = "[{index}] {0}")
        @EnumSource(UnusableAccount.class)
        @DisplayName("按账号开始认证时账号不可用返回相同的认证失败错误且不读取凭证")
        void startAssertion_unusableAccount_sameAuthFailure(UnusableAccount account) {
            User user = unusableAccountUser(account);
            when(userService.getByUsername("testuser")).thenReturn(user);

            BizException exception = assertThrows(BizException.class, () -> passkeyLoginService.startAssertion("testuser"));

            ErrorCode expected = ErrorCode.BIZ_PASSKEY_AUTH_FAILED;
            assertEquals(List.of(expected.getCode(), expected.getMessage(), expected.getHttpStatus()),
                    List.of(exception.getCode(), exception.getMessage(), exception.getHttpStatus()));
            verifyNoInteractions(userPasskeyMapper);
        }

        @ParameterizedTest(name = "[{index}] {0}")
        @EnumSource(UnusableAccount.class)
        @DisplayName("登录页按账号开始认证时账号不可用返回与免用户名认证相同的选项且不读取凭证")
        void startLoginAssertion_unusableAccount_sameAsUserless(UnusableAccount account) {
            User user = unusableAccountUser(account);
            when(userAccountIdentifierService.resolveLoginUser("testuser")).thenReturn(user);

            PasskeyAssertionOptionsResult result = passkeyLoginService.startLoginAssertion("testuser");
            PasskeyAssertionOptionsResult userless = passkeyLoginService.startAssertionUserless();

            assertTrue(relyingPartyService.getAndRemoveAssertionChallenge(result.getChallenge())
                    .orElseThrow().getUsername().isEmpty());
            result.setChallenge(null);
            userless.setChallenge(null);
            assertEquals(userless, result);
            verifyNoInteractions(userPasskeyMapper);
        }

        @Test
        @DisplayName("登录页按邮箱开始认证时返回对应账号的凭证")
        void startLoginAssertion_usableAccount_returnsAccountCredentials() {
            when(userAccountIdentifierService.resolveLoginUser("test@example.com")).thenReturn(testUser);
            when(userQueryService.getIdByUsername("testuser")).thenReturn(10);
            when(userPasskeyMapper.listByUserId(10)).thenReturn(List.of(storedPasskey));

            PasskeyAssertionOptionsResult result = passkeyLoginService.startLoginAssertion("test@example.com");

            assertEquals(List.of(authenticator.credentialIdBase64Url()),
                    result.getAllowCredentials().stream().map(PasskeyAssertionOptionsResult.AllowCredential::getId).toList());
            assertEquals(Optional.of("testuser"),
                    relyingPartyService.getAndRemoveAssertionChallenge(result.getChallenge()).orElseThrow().getUsername());
        }

        private User unusableAccountUser(UnusableAccount account) {
            return switch (account) {
                case MISSING -> null;
                case DISABLED -> {
                    testUser.setEnable(false);
                    yield testUser;
                }
                case EXTERNALLY_MANAGED -> {
                    when(externalAccountPolicy.isExternallyManaged(10)).thenReturn(true);
                    yield testUser;
                }
            };
        }

        @Test
        @DisplayName("签名有效时更新计数并返回本地用户，审计只记录脱敏凭证")
        void authenticateAssertion_validSignature_updatesCounterAndReturnsUser() {
            stubStoredCredentialAndUser();
            PasskeyLoginRequest request = assertionRequest(7L, ORIGIN);
            when(userPasskeyMapper.updateSignCountAndLastUsedAt(eq(authenticator.credentialIdBase64Url()),
                    eq(10), eq(7L), any(Date.class))).thenReturn(1);

            PasskeyLoginService.PasskeyAuthentication authentication = passkeyLoginService.authenticateAssertion(request);

            assertSame(testUser, authentication.user());
            assertEquals(authenticator.credentialIdBase64Url(), authentication.credentialId());
            verifyNoInteractions(auditLogService);
        }

        @Test
        @DisplayName("写入签名计数时已存计数已被推进则拒绝登录")
        void authenticateAssertion_counterAdvancedAfterVerification_rejected() {
            stubStoredCredentialAndUser();
            PasskeyLoginRequest request = assertionRequest(7L, ORIGIN);
            when(userPasskeyMapper.updateSignCountAndLastUsedAt(eq(authenticator.credentialIdBase64Url()),
                    eq(10), eq(7L), any(Date.class))).thenReturn(0);

            BizException exception = assertThrows(BizException.class, () -> passkeyLoginService.authenticateAssertion(request));

            assertEquals(ErrorCode.BIZ_PASSKEY_SIGNATURE_ERROR.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("完成登录创建会话、记录成功审计并回填密码过期标记")
        void finishAssertion_validSignature_logsInAndAudits() {
            stubStoredCredentialAndUser();
            PasskeyLoginRequest request = assertionRequest(6L, ORIGIN);
            LoginResult loginResult = new LoginResult("token", false);
            when(userPasskeyMapper.updateSignCountAndLastUsedAt(any(), eq(10), eq(6L), any(Date.class))).thenReturn(1);
            when(sessionLoginSupport.login(10, 30, LoginType.PASSKEY)).thenReturn(loginResult);
            when(passwordPolicyService.isPasswordExpired(testUser)).thenReturn(true);

            LoginResult result = passkeyLoginService.finishAssertion(request, 30);

            assertEquals("token", result.getToken());
            assertTrue(result.isPasswordExpired());
            Map<String, Object> detail = captureAuditSuccessDetail();
            assertEquals(Map.of("method", "PASSKEY", "credentialId", "Y3Jl***MDAx"), detail);
            verify(auditLogService, never()).fail(any(), any(), any(), any(), any(), any());
        }

        @Test
        @DisplayName("签名计数非零且未递增时拒绝登录，审计不关联用户并记录计数未递增")
        void authenticateAssertion_counterNotIncreased_rejectedAsSignatureError() {
            stubStoredCredential();
            PasskeyLoginRequest request = assertionRequest(5L, ORIGIN);

            BizException exception = assertThrows(BizException.class, () -> passkeyLoginService.authenticateAssertion(request));

            assertEquals(ErrorCode.BIZ_PASSKEY_SIGNATURE_ERROR.getCode(), exception.getCode());
            verify(userPasskeyMapper, never()).updateSignCountAndLastUsedAt(any(), any(), anyLong(), any());
            verify(auditLogService).fail(eq(AuditLogActionEnum.LOGIN_FAIL), eq("USER"), isNull(),
                    startsWith("credential:"), eq("用户 Passkey 登录失败"),
                    argThat(detail -> "Passkey 签名计数未递增".equals(((Map<?, ?>) detail).get("message"))));
        }

        @ParameterizedTest(name = "[{index}] 响应来源 {0}")
        @ValueSource(strings = {"https://evil.example.org", "http://example.com"})
        @DisplayName("响应来源与 RP 不一致时签名验证失败")
        void authenticateAssertion_originMismatch_rejected(String origin) {
            stubStoredCredential();
            PasskeyLoginRequest request = assertionRequest(9L, origin);

            BizException exception = assertThrows(BizException.class, () -> passkeyLoginService.authenticateAssertion(request));

            assertEquals(ErrorCode.BIZ_PASSKEY_SIGNATURE_ERROR.getCode(), exception.getCode());
            verify(userPasskeyMapper, never()).updateSignCountAndLastUsedAt(any(), any(), anyLong(), any());
        }

        @Test
        @DisplayName("由其他认证器私钥签名的断言被拒绝")
        void authenticateAssertion_signedByOtherKey_rejected() {
            stubStoredCredential();
            WebAuthnTestAuthenticator attacker = new WebAuthnTestAuthenticator("credential-id-0001".getBytes());
            String challenge = passkeyLoginService.startAssertionUserless().getChallenge();
            PasskeyLoginRequest request = loginRequest(challenge,
                    attacker.assertionJson(challenge, ORIGIN, RP_ID, 9L, "10".getBytes()));

            BizException exception = assertThrows(BizException.class, () -> passkeyLoginService.authenticateAssertion(request));

            assertEquals(ErrorCode.BIZ_PASSKEY_SIGNATURE_ERROR.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("userHandle 指向其他用户时拒绝，不会登录凭证所有者之外的账号")
        void authenticateAssertion_userHandleOfAnotherUser_rejected() {
            when(userPasskeyMapper.findByCredentialId(authenticator.credentialIdBase64Url())).thenReturn(storedPasskey);
            String challenge = passkeyLoginService.startAssertionUserless().getChallenge();
            PasskeyLoginRequest request = loginRequest(challenge,
                    authenticator.assertionJson(challenge, ORIGIN, RP_ID, 9L, "11".getBytes()));

            BizException exception = assertThrows(BizException.class, () -> passkeyLoginService.authenticateAssertion(request));

            assertEquals(ErrorCode.BIZ_PASSKEY_SIGNATURE_ERROR.getCode(), exception.getCode());
            verify(userPasskeyMapper, never()).updateSignCountAndLastUsedAt(any(), any(), anyLong(), any());
        }

        @Test
        @DisplayName("凭证未绑定任何用户时返回凭证无效并按凭证记录失败审计")
        void authenticateAssertion_unknownCredential_credentialInvalid() {
            when(userPasskeyMapper.findByCredentialId(authenticator.credentialIdBase64Url())).thenReturn(null);
            PasskeyLoginRequest request = assertionRequest(9L, ORIGIN);

            BizException exception = assertThrows(BizException.class, () -> passkeyLoginService.authenticateAssertion(request));

            assertEquals(ErrorCode.BIZ_PASSKEY_CREDENTIAL_INVALID.getCode(), exception.getCode());
            verify(auditLogService).fail(eq(AuditLogActionEnum.LOGIN_FAIL), eq("USER"), isNull(),
                    startsWith("credential:"), eq("用户 Passkey 登录失败"), any());
            assertEquals(exception.getMessage(), captureAuditFailDetail().get("message"));
        }

        @Test
        @DisplayName("Challenge 只能使用一次")
        void authenticateAssertion_challengeIsSingleUse() {
            stubStoredCredentialAndUser();
            PasskeyLoginRequest request = assertionRequest(7L, ORIGIN);
            when(userPasskeyMapper.updateSignCountAndLastUsedAt(any(), eq(10), eq(7L), any(Date.class))).thenReturn(1);
            passkeyLoginService.authenticateAssertion(request);

            BizException exception = assertThrows(BizException.class, () -> passkeyLoginService.authenticateAssertion(request));

            assertEquals(ErrorCode.BIZ_PASSKEY_LOGIN_CHALLENGE_EXPIRED.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("断言验证通过后用户被禁用或不存在时拒绝登录，审计记录用户名")
        void authenticateAssertion_userDisabled_rejectedAndAuditedWithUsername() {
            testUser.setEnable(false);
            stubStoredCredentialAndUser();
            PasskeyLoginRequest request = assertionRequest(7L, ORIGIN);

            BizException exception = assertThrows(BizException.class, () -> passkeyLoginService.authenticateAssertion(request));

            assertEquals(ErrorCode.BIZ_USER_DISABLED.getCode(), exception.getCode());
            verify(userPasskeyMapper, never()).updateSignCountAndLastUsedAt(any(), any(), anyLong(), any());
            verify(auditLogService).fail(eq(AuditLogActionEnum.LOGIN_FAIL), eq("USER"), isNull(),
                    eq("testuser"), eq("用户 Passkey 登录失败"), any());
        }

        @Test
        @DisplayName("断言验证通过后用户为外部目录管理的账号时拒绝登录")
        void authenticateAssertion_externallyManaged_rejected() {
            stubStoredCredentialAndUser();
            when(externalAccountPolicy.isExternallyManaged(10)).thenReturn(true);
            PasskeyLoginRequest request = assertionRequest(7L, ORIGIN);

            BizException exception = assertThrows(BizException.class, () -> passkeyLoginService.authenticateAssertion(request));

            assertEquals(ErrorCode.BIZ_PASSKEY_AUTH_FAILED.getCode(), exception.getCode());
            verify(userPasskeyMapper, never()).updateSignCountAndLastUsedAt(any(), any(), anyLong(), any());
        }

        @Test
        @DisplayName("凭证 JSON 非法时返回登录失败，审计不含客户端原始数据")
        void authenticateAssertion_malformedCredentialJson_loginFailed() {
            String challenge = passkeyLoginService.startAssertionUserless().getChallenge();
            PasskeyLoginRequest request = loginRequest(challenge, "{\"id\":\"raw-client-secret\"");

            BizException exception = assertThrows(BizException.class, () -> passkeyLoginService.authenticateAssertion(request));

            assertEquals(ErrorCode.BIZ_PASSKEY_LOGIN_FAILED.getCode(), exception.getCode());
            verify(auditLogService).fail(eq(AuditLogActionEnum.LOGIN_FAIL), eq("USER"), isNull(),
                    isNull(), eq("用户 Passkey 登录失败"), argThat(detail -> !detail.toString().contains("raw-client-secret")));
        }

        @Test
        @DisplayName("Passkey 未启用时不能完成认证且不消费 Challenge")
        void authenticateAssertion_disabled_rejectedWithoutConsumingChallenge() {
            String challenge = passkeyLoginService.startAssertionUserless().getChallenge();
            config.setPasskeyEnable(false);

            BizException exception = assertThrows(BizException.class,
                    () -> passkeyLoginService.authenticateAssertion(loginRequest(challenge, "{}")));

            assertEquals(ErrorCode.BIZ_PASSKEY_DISABLED.getCode(), exception.getCode());
            assertTrue(relyingPartyService.getAndRemoveAssertionChallenge(challenge).isPresent());
        }

        @Test
        @DisplayName("isPasskeyEnabled 仅在配置明确启用时为真")
        void isPasskeyEnabled_followsConfig() {
            assertTrue(passkeyLoginService.isPasskeyEnabled());

            config.setPasskeyEnable(null);
            assertFalse(passkeyLoginService.isPasskeyEnabled());
        }

        @ParameterizedTest(name = "[{index}] {0} -> {1}")
        @CsvSource(value = {
                "'{\"rawId\":\"raw-credential-value\"}', credential:raw-***alue",
                "'{\"id\":null,\"rawId\":\"raw-credential-value\"}', credential:raw-***alue",
                "'{}', NIL",
                "'   ', NIL"
        }, nullValues = "NIL")
        @DisplayName("Challenge 失效的失败审计按 id、rawId 顺序提取凭证并脱敏")
        void authenticateAssertion_expiredChallenge_auditsCredentialFromJson(String credentialJson, String resourceName) {
            PasskeyLoginRequest request = loginRequest("never-issued", credentialJson);

            assertThrows(BizException.class, () -> passkeyLoginService.authenticateAssertion(request));

            verify(auditLogService).fail(eq(AuditLogActionEnum.LOGIN_FAIL), eq("USER"), isNull(),
                    eq(resourceName), eq("用户 Passkey 登录失败"), any());
        }

        private void stubStoredCredentialAndUser() {
            stubStoredCredential();
            when(userService.getByUsername("testuser")).thenReturn(testUser);
        }

        private void stubStoredCredential() {
            when(userPasskeyMapper.findByCredentialId(authenticator.credentialIdBase64Url())).thenReturn(storedPasskey);
            when(userQueryService.getById(10)).thenReturn(testUser);
        }

        private PasskeyLoginRequest assertionRequest(long signCount, String origin) {
            String challenge = passkeyLoginService.startAssertionUserless().getChallenge();
            return loginRequest(challenge,
                    authenticator.assertionJson(challenge, origin, RP_ID, signCount, "10".getBytes()));
        }

        private PasskeyLoginRequest loginRequest(String challenge, String credentialJson) {
            PasskeyLoginRequest request = new PasskeyLoginRequest();
            request.setChallenge(challenge);
            request.setCredentialJson(credentialJson);
            return request;
        }

    }

}