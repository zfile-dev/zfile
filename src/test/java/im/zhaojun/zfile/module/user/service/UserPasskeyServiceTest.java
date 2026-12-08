package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.user.model.request.PasskeyRegisterRequest;
import im.zhaojun.zfile.module.user.model.result.PasskeyCredentialCreationOptionsResult;
import im.zhaojun.zfile.testutil.WebAuthnTestAuthenticator;
import org.junit.jupiter.api.AfterEach;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.user.mapper.UserPasskeyMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.entity.UserPasskey;
import im.zhaojun.zfile.module.user.model.result.PasskeyInfoResult;
import im.zhaojun.zfile.module.user.service.login.PasskeyLoginService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * UserPasskeyService 单元测试
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Passkey 服务测试")
class UserPasskeyServiceTest {

    private static final BizException EXTERNALLY_MANAGED = new BizException(ErrorCode.BIZ_FORBIDDEN);

    @InjectMocks
    private UserPasskeyService userPasskeyService;

    @Mock
    private UserPasskeyMapper userPasskeyMapper;

    @Mock
    private PasskeyRelyingPartyService passkeyRelyingPartyService;

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private PasskeyLoginService passkeyLoginService;

    @Mock
    private UserQueryService userQueryService;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private ExternalAccountPolicy externalAccountPolicy;

    private User testUser;

    @BeforeEach
    void setUp() {
        testUser = new User();
        testUser.setId(10);
        testUser.setUsername("testuser");
        testUser.setNickname("测试用户");
        testUser.setEnable(true);
    }

    @Nested
    @DisplayName("startRegistration() 测试")
    class StartRegistrationTest {

        @Test
        @DisplayName("用户不存在抛出异常")
        void startRegistration_userNotExist() {
            when(userQueryService.getById(999)).thenReturn(null);

            assertThrows(BizException.class, () -> userPasskeyService.startRegistration(999));
        }

        @Test
        @DisplayName("超过绑定数量限制抛出异常")
        void startRegistration_exceedLimit() {
            when(userQueryService.getById(10)).thenReturn(testUser);
            when(userPasskeyMapper.countByUserId(10)).thenReturn(10); // MAX_PASSKEY_PER_USER = 10

            BizException exception = assertThrows(BizException.class,
                    () -> userPasskeyService.startRegistration(10));
            assertEquals("42101", exception.getCode());
        }

        @Test
        @DisplayName("外部目录管理的用户不允许绑定 Passkey")
        void startRegistration_externallyManaged_shouldReject() {
            doThrow(EXTERNALLY_MANAGED).when(externalAccountPolicy).requireLocallyManaged(10);

            BizException exception = assertThrows(BizException.class,
                    () -> userPasskeyService.startRegistration(10));

            assertSame(EXTERNALLY_MANAGED, exception);
            verify(userQueryService, never()).getById(10);
        }

    }

    @Nested
    @DisplayName("listPasskeys() 测试")
    class ListPasskeysTest {

        @Test
        @DisplayName("获取用户 Passkey 列表成功")
        void listPasskeys_success() {
            UserPasskey passkey1 = new UserPasskey();
            passkey1.setCredentialId("credential1");
            passkey1.setDeviceName("MacBook Pro");
            passkey1.setCreatedAt(new Date());

            UserPasskey passkey2 = new UserPasskey();
            passkey2.setCredentialId("credential2");
            passkey2.setDeviceName("iPhone");
            passkey2.setCreatedAt(new Date());
            passkey2.setLastUsedAt(new Date());

            when(userPasskeyMapper.listByUserId(10)).thenReturn(Arrays.asList(passkey1, passkey2));

            List<PasskeyInfoResult> result = userPasskeyService.listPasskeys(10);

            assertEquals(2, result.size());
            assertEquals("credential1", result.get(0).getCredentialId());
            assertEquals("MacBook Pro", result.get(0).getDeviceName());
            assertEquals("credential2", result.get(1).getCredentialId());
            assertEquals("iPhone", result.get(1).getDeviceName());
        }

        @Test
        @DisplayName("用户无 Passkey 返回空列表")
        void listPasskeys_empty() {
            when(userPasskeyMapper.listByUserId(10)).thenReturn(Collections.emptyList());

            List<PasskeyInfoResult> result = userPasskeyService.listPasskeys(10);

            assertTrue(result.isEmpty());
        }

    }

    @Nested
    @DisplayName("deletePasskey() 测试")
    class DeletePasskeyTest {

        @Test
        @DisplayName("删除不存在或他人的 Passkey（影响行数为 0）时抛出业务异常且不写审计")
        void deletePasskey_notFound_shouldThrowBizException() {
            when(userQueryService.getById(10)).thenReturn(testUser);
            when(userPasskeyMapper.deleteByUserIdAndCredentialId(10, "credential1")).thenReturn(0);

            BizException exception = assertThrows(BizException.class,
                    () -> userPasskeyService.deletePasskey(10, "credential1"));

            assertEquals("42106", exception.getCode());
            verifyNoInteractions(auditLogService);
        }

    }

    @Nested
    @DisplayName("注册与删除完整流程")
    class RegistrationFlowTest {

        private static final String ORIGIN = "https://example.com";

        private static final String RP_ID = "example.com";

        private PasskeyRelyingPartyService relyingPartyService;

        private UserPasskeyService flowService;

        private WebAuthnTestAuthenticator authenticator;

        @BeforeEach
        void setUpFlow() {
            SystemConfigDTO config = new SystemConfigDTO();
            config.setPasskeyEnable(true);
            config.setFrontDomain(ORIGIN);
            when(systemConfigService.getSystemConfig()).thenReturn(config);

            relyingPartyService = new PasskeyRelyingPartyService(systemConfigService, userPasskeyMapper,
                    userQueryService);
            PasskeyLoginService loginService = new PasskeyLoginService(null, null, systemConfigService, null, null,
                    null, null, null, null);
            flowService = new UserPasskeyService(userPasskeyMapper, relyingPartyService, loginService,
                    userQueryService, auditLogService, externalAccountPolicy);

            authenticator = new WebAuthnTestAuthenticator("credential-id-0001".getBytes());
            MockHttpServletRequest servletRequest = new MockHttpServletRequest();
            servletRequest.setRemoteAddr("127.0.0.1");
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(servletRequest));
        }

        @AfterEach
        void tearDownFlow() {
            RequestContextHolder.resetRequestAttributes();
        }

        @Test
        @DisplayName("开始注册返回选项并缓存 Challenge，已绑定凭证进入排除列表且损坏凭证被忽略")
        void startRegistration_success_returnsOptionsAndCachesChallenge() {
            UserPasskey bound = new UserPasskey();
            bound.setCredentialId(authenticator.credentialIdBase64Url());
            UserPasskey broken = new UserPasskey();
            broken.setCredentialId("invalid credential id");
            when(userQueryService.getById(10)).thenReturn(testUser);
            when(userPasskeyMapper.countByUserId(10)).thenReturn(9);
            when(userPasskeyMapper.listByUserId(10)).thenReturn(List.of(bound, broken));

            PasskeyCredentialCreationOptionsResult result = flowService.startRegistration(10);

            assertEquals(RP_ID, result.getRpId());
            assertEquals("ZFile", result.getRpName());
            assertEquals(Base64.getUrlEncoder().withoutPadding().encodeToString("10".getBytes()), result.getUserId());
            assertEquals("testuser", result.getUserName());
            assertEquals("测试用户", result.getUserDisplayName());
            assertEquals(300000L, result.getTimeout());
            assertEquals("preferred", result.getAuthenticatorSelection().getResidentKey());
            assertEquals("preferred", result.getAuthenticatorSelection().getUserVerification());
            assertEquals(1, result.getExcludeCredentials().size());
            assertEquals(authenticator.credentialIdBase64Url(), result.getExcludeCredentials().get(0).getId());
            assertEquals("public-key", result.getExcludeCredentials().get(0).getType());
            assertTrue(result.getPubKeyCredParams().stream().anyMatch(param -> param.getAlg() == -7L));
            assertTrue(relyingPartyService.getAndRemoveRegistrationChallenge(result.getChallenge()).isPresent());
        }

        @Test
        @DisplayName("用户没有昵称时显示名使用用户名")
        void startRegistration_noNickname_displayNameFallsBackToUsername() {
            testUser.setNickname(null);
            when(userQueryService.getById(10)).thenReturn(testUser);
            when(userPasskeyMapper.countByUserId(10)).thenReturn(0);
            when(userPasskeyMapper.listByUserId(10)).thenReturn(List.of());

            PasskeyCredentialCreationOptionsResult result = flowService.startRegistration(10);

            assertEquals("testuser", result.getUserDisplayName());
            assertTrue(result.getExcludeCredentials().isEmpty());
        }

        @Test
        @DisplayName("Passkey 未启用时开始注册不查询用户")
        void startRegistration_disabled_rejectsBeforeLookup() {
            SystemConfigDTO config = new SystemConfigDTO();
            config.setPasskeyEnable(false);
            when(systemConfigService.getSystemConfig()).thenReturn(config);

            BizException exception = assertThrows(BizException.class, () -> flowService.startRegistration(10));

            assertEquals(ErrorCode.BIZ_PASSKEY_DISABLED.getCode(), exception.getCode());
            verifyNoInteractions(userQueryService, userPasskeyMapper);
        }

        @Test
        @DisplayName("完成注册保存凭证公钥、签名计数、传输方式和设备名，并写入审计")
        void finishRegistration_success_persistsCredentialAndAudits() {
            when(userQueryService.getById(10)).thenReturn(testUser);
            PasskeyRegisterRequest request = beginRegistration("  我的 MacBook  ", List.of("internal"));

            flowService.finishRegistration(10, request);

            ArgumentCaptor<UserPasskey> captor = ArgumentCaptor.forClass(UserPasskey.class);
            verify(userPasskeyMapper).insert(captor.capture());
            UserPasskey saved = captor.getValue();
            assertEquals(10, saved.getUserId());
            assertEquals(authenticator.credentialIdBase64Url(), saved.getCredentialId());
            assertArrayEquals(authenticator.publicKeyCose(), saved.getPublicKeyCose());
            assertEquals(0L, saved.getSignCount());
            assertEquals("00000000000000000000000000000000", saved.getAaguid());
            assertEquals("我的 MacBook", saved.getDeviceName());
            assertEquals("internal", saved.getTransports());
            assertNotNull(saved.getCreatedAt());
            verify(auditLogService).success(eq(AuditLogActionEnum.PASSKEY_BIND), eq("USER"), eq(10),
                    eq("testuser"), eq("绑定 Passkey: 我的 MacBook"), argThat(detail -> detail.toString().contains("ip=127.0.0.1")
                            && !detail.toString().contains(authenticator.credentialIdBase64Url())));
        }

        @ParameterizedTest(name = "[{index}] 设备名 [{0}]")
        @CsvSource(value = {"NIL,未命名设备", "'   ',未命名设备"}, nullValues = "NIL")
        @DisplayName("设备名为空白时使用默认名称")
        void finishRegistration_blankDeviceName_usesDefault(String deviceName, String expected) {
            when(userQueryService.getById(10)).thenReturn(testUser);
            PasskeyRegisterRequest request = beginRegistration(deviceName, List.of());

            flowService.finishRegistration(10, request);

            ArgumentCaptor<UserPasskey> captor = ArgumentCaptor.forClass(UserPasskey.class);
            verify(userPasskeyMapper).insert(captor.capture());
            assertEquals(expected, captor.getValue().getDeviceName());
            assertNull(captor.getValue().getTransports());
        }

        @Test
        @DisplayName("设备名超过 100 字符时截断")
        void finishRegistration_longDeviceName_truncatedToHundred() {
            when(userQueryService.getById(10)).thenReturn(testUser);
            PasskeyRegisterRequest request = beginRegistration("设".repeat(150), List.of("usb", "nfc"));

            flowService.finishRegistration(10, request);

            ArgumentCaptor<UserPasskey> captor = ArgumentCaptor.forClass(UserPasskey.class);
            verify(userPasskeyMapper).insert(captor.capture());
            assertEquals("设".repeat(100), captor.getValue().getDeviceName());
            assertEquals(Set.of("usb", "nfc"), Set.of(captor.getValue().getTransports().split(",")));
        }

        @Test
        @DisplayName("Challenge 不存在或已被消费时拒绝注册")
        void finishRegistration_unknownChallenge_rejected() {
            when(userQueryService.getById(10)).thenReturn(testUser);
            PasskeyRegisterRequest request = new PasskeyRegisterRequest();
            request.setChallenge("never-issued");
            request.setCredentialJson("{}");

            BizException exception = assertThrows(BizException.class, () -> flowService.finishRegistration(10, request));

            assertEquals(ErrorCode.BIZ_PASSKEY_CHALLENGE_EXPIRED.getCode(), exception.getCode());
            verify(userPasskeyMapper, never()).insert(any(UserPasskey.class));
        }

        @Test
        @DisplayName("同一 Challenge 完成注册后不能再次使用")
        void finishRegistration_challengeIsSingleUse() {
            when(userQueryService.getById(10)).thenReturn(testUser);
            PasskeyRegisterRequest request = beginRegistration("设备", List.of());
            flowService.finishRegistration(10, request);

            BizException exception = assertThrows(BizException.class, () -> flowService.finishRegistration(10, request));

            assertEquals(ErrorCode.BIZ_PASSKEY_CHALLENGE_EXPIRED.getCode(), exception.getCode());
            verify(userPasskeyMapper, times(1)).insert(any(UserPasskey.class));
        }

        @ParameterizedTest(name = "[{index}] 响应来源 {0}")
        @ValueSource(strings = {"https://evil.example.org", "http://example.com"})
        @DisplayName("响应声明的来源与 RP 不一致时注册验证失败，且 Challenge 已失效")
        void finishRegistration_originMismatch_failsVerificationAndBurnsChallenge(String origin) {
            when(userQueryService.getById(10)).thenReturn(testUser);
            String challenge = flowService.startRegistration(10).getChallenge();
            PasskeyRegisterRequest request = registerRequest(challenge,
                    authenticator.registrationJson(challenge, origin, RP_ID, List.of()), "设备");

            BizException exception = assertThrows(BizException.class, () -> flowService.finishRegistration(10, request));

            assertEquals(ErrorCode.BIZ_PASSKEY_VERIFY_FAILED.getCode(), exception.getCode());
            assertTrue(relyingPartyService.getAndRemoveRegistrationChallenge(challenge).isEmpty());
            verify(userPasskeyMapper, never()).insert(any(UserPasskey.class));
        }

        @Test
        @DisplayName("响应中的 Challenge 与下发的不一致时注册验证失败")
        void finishRegistration_challengeMismatch_failsVerification() {
            when(userQueryService.getById(10)).thenReturn(testUser);
            String challenge = flowService.startRegistration(10).getChallenge();
            String otherChallenge = Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[32]);
            PasskeyRegisterRequest request = registerRequest(challenge,
                    authenticator.registrationJson(otherChallenge, ORIGIN, RP_ID, List.of()), "设备");

            BizException exception = assertThrows(BizException.class, () -> flowService.finishRegistration(10, request));

            assertEquals(ErrorCode.BIZ_PASSKEY_VERIFY_FAILED.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("凭证 JSON 无法解析时返回注册失败")
        void finishRegistration_malformedCredentialJson_registerFailed() {
            when(userQueryService.getById(10)).thenReturn(testUser);
            String challenge = flowService.startRegistration(10).getChallenge();

            BizException exception = assertThrows(BizException.class, () -> flowService.finishRegistration(
                    10, registerRequest(challenge, "not json", "设备")));

            assertEquals(ErrorCode.BIZ_PASSKEY_REGISTER_FAILED.getCode(), exception.getCode());
            verify(userPasskeyMapper, never()).insert(any(UserPasskey.class));
        }

        @Test
        @DisplayName("保存凭证失败时返回注册失败且不写审计")
        void finishRegistration_insertFails_registerFailedWithoutAudit() {
            when(userQueryService.getById(10)).thenReturn(testUser);
            when(userPasskeyMapper.insert(any(UserPasskey.class))).thenThrow(new IllegalStateException("db down"));
            PasskeyRegisterRequest request = beginRegistration("设备", List.of());

            BizException exception = assertThrows(BizException.class, () -> flowService.finishRegistration(10, request));

            assertEquals(ErrorCode.BIZ_PASSKEY_REGISTER_FAILED.getCode(), exception.getCode());
            verifyNoInteractions(auditLogService);
        }

        @Test
        @DisplayName("凭证已被注册时返回凭证已存在错误")
        void finishRegistration_credentialAlreadyBound_reportsCredentialExist() {
            when(userQueryService.getById(10)).thenReturn(testUser);
            // 第一次查询来自 WebAuthn 库的凭证重复校验（此时尚未被并发注册），第二次为服务自身的重复检查
            when(userPasskeyMapper.findByCredentialId(authenticator.credentialIdBase64Url()))
                    .thenReturn(null, new UserPasskey());
            PasskeyRegisterRequest request = beginRegistration("设备", List.of());

            BizException exception = assertThrows(BizException.class, () -> flowService.finishRegistration(10, request));

            assertEquals(ErrorCode.BIZ_PASSKEY_CREDENTIAL_EXIST.getCode(), exception.getCode());
            verify(userPasskeyMapper, never()).insert(any(UserPasskey.class));
        }

        @Test
        @DisplayName("用户不存在时完成注册失败")
        void finishRegistration_userMissing_rejected() {
            when(userQueryService.getById(10)).thenReturn(null);
            PasskeyRegisterRequest request = new PasskeyRegisterRequest();
            request.setChallenge("any");
            request.setCredentialJson("{}");

            BizException exception = assertThrows(BizException.class, () -> flowService.finishRegistration(10, request));

            assertEquals(ErrorCode.BIZ_USER_NOT_EXIST.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("Passkey 未启用时完成注册不查询用户")
        void finishRegistration_disabled_rejectsBeforeLookup() {
            SystemConfigDTO config = new SystemConfigDTO();
            config.setPasskeyEnable(false);
            when(systemConfigService.getSystemConfig()).thenReturn(config);

            BizException exception = assertThrows(BizException.class,
                    () -> flowService.finishRegistration(10, new PasskeyRegisterRequest()));

            assertEquals(ErrorCode.BIZ_PASSKEY_DISABLED.getCode(), exception.getCode());
            verifyNoInteractions(userQueryService);
        }

        @Test
        @DisplayName("外部目录管理的用户不能完成 Passkey 注册")
        void finishRegistration_externallyManaged_rejected() {
            doThrow(EXTERNALLY_MANAGED).when(externalAccountPolicy).requireLocallyManaged(10);

            BizException exception = assertThrows(BizException.class,
                    () -> flowService.finishRegistration(10, new PasskeyRegisterRequest()));

            assertSame(EXTERNALLY_MANAGED, exception);
            verifyNoInteractions(userQueryService);
        }

        @Test
        @DisplayName("删除 Passkey 成功时写入脱敏凭证 ID 和客户端 IP 的审计")
        void deletePasskey_success_auditsMaskedCredential() {
            when(userQueryService.getById(10)).thenReturn(testUser);
            when(userPasskeyMapper.deleteByUserIdAndCredentialId(10, "ABCDEFGHIJKLMNOP")).thenReturn(1);

            flowService.deletePasskey(10, "ABCDEFGHIJKLMNOP");

            verify(auditLogService).success(eq(AuditLogActionEnum.PASSKEY_DELETE), eq("USER"), eq(10),
                    eq("testuser"), eq("删除 Passkey"), argThat(detail -> detail.toString().contains("credentialId=ABCD")
                            && detail.toString().contains("ip=127.0.0.1")
                            && !detail.toString().contains("ABCDEFGHIJKLMNOP")));
        }

        @Test
        @DisplayName("删除时用户记录缺失仍按凭证归属删除，审计用户名为空")
        void deletePasskey_userMissing_auditsWithoutUsername() {
            when(userQueryService.getById(10)).thenReturn(null);
            when(userPasskeyMapper.deleteByUserIdAndCredentialId(10, "ABCDEFGHIJKLMNOP")).thenReturn(1);

            flowService.deletePasskey(10, "ABCDEFGHIJKLMNOP");

            verify(auditLogService).success(eq(AuditLogActionEnum.PASSKEY_DELETE), eq("USER"), eq(10),
                    isNull(), eq("删除 Passkey"), any());
        }

        @Test
        @DisplayName("Passkey 未启用时不能删除")
        void deletePasskey_disabled_rejected() {
            SystemConfigDTO config = new SystemConfigDTO();
            config.setPasskeyEnable(false);
            when(systemConfigService.getSystemConfig()).thenReturn(config);

            BizException exception = assertThrows(BizException.class, () -> flowService.deletePasskey(10, "credential"));

            assertEquals(ErrorCode.BIZ_PASSKEY_DISABLED.getCode(), exception.getCode());
            verifyNoInteractions(userPasskeyMapper);
        }

        private PasskeyRegisterRequest beginRegistration(String deviceName, List<String> transports) {
            when(userPasskeyMapper.countByUserId(10)).thenReturn(0);
            when(userPasskeyMapper.listByUserId(10)).thenReturn(List.of());
            String challenge = flowService.startRegistration(10).getChallenge();
            return registerRequest(challenge,
                    authenticator.registrationJson(challenge, ORIGIN, RP_ID, transports), deviceName);
        }

        private PasskeyRegisterRequest registerRequest(String challenge, String credentialJson, String deviceName) {
            PasskeyRegisterRequest request = new PasskeyRegisterRequest();
            request.setChallenge(challenge);
            request.setCredentialJson(credentialJson);
            request.setDeviceName(deviceName);
            return request;
        }

    }

}