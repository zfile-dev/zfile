package im.zhaojun.zfile.module.user.service;

import com.yubico.webauthn.AssertionRequest;
import com.yubico.webauthn.CredentialRepository;
import com.yubico.webauthn.RegisteredCredential;
import com.yubico.webauthn.RelyingParty;
import com.yubico.webauthn.StartAssertionOptions;
import com.yubico.webauthn.StartRegistrationOptions;
import com.yubico.webauthn.data.AuthenticatorTransport;
import com.yubico.webauthn.data.ByteArray;
import com.yubico.webauthn.data.PublicKeyCredentialCreationOptions;
import com.yubico.webauthn.data.PublicKeyCredentialDescriptor;
import com.yubico.webauthn.data.UserIdentity;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.user.mapper.UserPasskeyMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.entity.UserPasskey;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Passkey RelyingParty Service")
class PasskeyRelyingPartyServiceTest {

    private final SystemConfigService systemConfigService = mock(SystemConfigService.class);

    private final UserPasskeyMapper userPasskeyMapper = mock(UserPasskeyMapper.class);

    private final UserQueryService userQueryService = mock(UserQueryService.class);

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Nested
    @DisplayName("buildRelyingParty")
    class BuildRelyingPartyTest {

        @Test
        @DisplayName("使用 frontDomain 解析 RP ID、Origin 和站点名称")
        void buildRelyingParty_frontDomain_shouldNormalizeOrigin() {
            when(systemConfigService.getSystemConfig()).thenReturn(config("https://example.com:443/app", "Demo Site"));
            PasskeyRelyingPartyService service = createService();

            RelyingParty relyingParty = service.buildRelyingParty();

            assertEquals("example.com", relyingParty.getIdentity().getId());
            assertEquals("Demo Site", relyingParty.getIdentity().getName());
            assertEquals(java.util.Set.of("https://example.com"), relyingParty.getOrigins());
        }

        @Test
        @DisplayName("站点名称为空时使用默认 RP 名称")
        void buildRelyingParty_blankSiteName_shouldUseDefaultName() {
            when(systemConfigService.getSystemConfig()).thenReturn(config("https://example.com", ""));
            PasskeyRelyingPartyService service = createService();

            RelyingParty relyingParty = service.buildRelyingParty();

            assertEquals("ZFile", relyingParty.getIdentity().getName());
        }

        @ParameterizedTest(name = "[{index}] {0} -> {1}")
        @CsvSource({
                "http://example.com:80/path, http://example.com",
                "https://example.com:8443, https://example.com:8443",
                "http://example.com:443, http://example.com:443",
                "'  https://example.com  ', https://example.com"
        })
        @DisplayName("Origin 省略协议默认端口并保留自定义端口")
        void buildRelyingParty_origin_dropsOnlyDefaultPort(String frontDomain, String expectedOrigin) {
            when(systemConfigService.getSystemConfig()).thenReturn(config(frontDomain, "Demo Site"));

            RelyingParty relyingParty = createService().buildRelyingParty();

            assertEquals(Set.of(expectedOrigin), relyingParty.getOrigins());
            assertEquals("example.com", relyingParty.getIdentity().getId());
        }

        @ParameterizedTest
        @ValueSource(strings = {"example.com", "http://", "https:///path"})
        @DisplayName("frontDomain 缺少协议或主机名时抛出配置异常")
        void buildRelyingParty_originWithoutHost_throwsConfigInvalid(String frontDomain) {
            when(systemConfigService.getSystemConfig()).thenReturn(config(frontDomain, "Demo Site"));

            BizException exception = assertThrows(BizException.class, () -> createService().buildRelyingParty());

            assertEquals(ErrorCode.BIZ_PASSKEY_CONFIG_INVALID.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("未配置 frontDomain 时使用请求 Origin")
        void buildRelyingParty_noFrontDomain_usesRequestOrigin() {
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.addHeader("Origin", "https://front.example.org:8443");
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
            when(systemConfigService.getSystemConfig()).thenReturn(config(null, "Demo Site"));

            RelyingParty relyingParty = createService().buildRelyingParty();

            assertEquals("front.example.org", relyingParty.getIdentity().getId());
            assertEquals(Set.of("https://front.example.org:8443"), relyingParty.getOrigins());
        }

        @Test
        @DisplayName("请求 Origin 缺少协议时抛出配置异常")
        void buildRelyingParty_requestOriginWithoutScheme_throwsConfigInvalid() {
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.addHeader("Origin", "front.example.org");
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
            when(systemConfigService.getSystemConfig()).thenReturn(config(null, "Demo Site"));

            BizException exception = assertThrows(BizException.class, () -> createService().buildRelyingParty());

            assertEquals(ErrorCode.BIZ_PASSKEY_CONFIG_INVALID.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("无 frontDomain 且无请求 Origin 时使用真实前端域名")
        void buildRelyingParty_noRequestOrigin_usesRealFrontDomain() {
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
            when(systemConfigService.getSystemConfig()).thenReturn(config(null, "Demo Site"));
            when(systemConfigService.getRealFrontDomain()).thenReturn("https://real.example.net");

            RelyingParty relyingParty = createService().buildRelyingParty();

            assertEquals("real.example.net", relyingParty.getIdentity().getId());
            assertEquals(Set.of("https://real.example.net"), relyingParty.getOrigins());
        }

        @Test
        @DisplayName("没有任何前端域名来源时回退 localhost")
        void buildRelyingParty_noOriginSource_fallsBackToLocalhost() {
            when(systemConfigService.getSystemConfig()).thenReturn(config(null, "Demo Site"));

            RelyingParty relyingParty = createService().buildRelyingParty();

            assertEquals("localhost", relyingParty.getIdentity().getId());
            assertEquals(Set.of("http://localhost:8080", "https://localhost:8080"), relyingParty.getOrigins());
        }

    }

    @Nested
    @DisplayName("Challenge 缓存")
    class ChallengeCacheTest {

        @Test
        @DisplayName("注册 Challenge 只能被消费一次")
        void registrationChallenge_consumedOnce() {
            when(systemConfigService.getSystemConfig()).thenReturn(config("https://example.com", "Demo Site"));
            PasskeyRelyingPartyService service = createService();
            PublicKeyCredentialCreationOptions options = service.buildRelyingParty().startRegistration(
                    StartRegistrationOptions.builder().user(UserIdentity.builder()
                            .name("demo").displayName("Demo").id(new ByteArray("10".getBytes())).build()).build());
            service.cacheRegistrationChallenge(options);
            String challenge = options.getChallenge().getBase64Url();

            assertSame(options, service.getAndRemoveRegistrationChallenge(challenge).orElseThrow());
            assertTrue(service.getAndRemoveRegistrationChallenge(challenge).isEmpty());
        }

        @Test
        @DisplayName("认证 Challenge 只能被消费一次，且与注册缓存互不串用")
        void assertionChallenge_consumedOnce_separateFromRegistration() {
            when(systemConfigService.getSystemConfig()).thenReturn(config("https://example.com", "Demo Site"));
            PasskeyRelyingPartyService service = createService();
            AssertionRequest request = service.buildRelyingParty().startAssertion(StartAssertionOptions.builder().build());
            service.cacheAssertionChallenge(request);
            String challenge = request.getPublicKeyCredentialRequestOptions().getChallenge().getBase64Url();

            assertTrue(service.getAndRemoveRegistrationChallenge(challenge).isEmpty());
            assertSame(request, service.getAndRemoveAssertionChallenge(challenge).orElseThrow());
            assertTrue(service.getAndRemoveAssertionChallenge(challenge).isEmpty());
        }

        @Test
        @DisplayName("未缓存的 Challenge 返回空")
        void unknownChallenge_returnsEmpty() {
            PasskeyRelyingPartyService service = createService();

            assertTrue(service.getAndRemoveRegistrationChallenge("unknown").isEmpty());
            assertTrue(service.getAndRemoveAssertionChallenge("unknown").isEmpty());
        }

    }

    @Nested
    @DisplayName("CredentialRepository 查询")
    class CredentialLookupTest {

        @Test
        @DisplayName("用户存在时返回凭证描述符，传输方式去空白并丢弃空项")
        void getCredentialIdsForUsername_parsesTransports() {
            UserPasskey passkey = passkey(10, new ByteArray("credential".getBytes()), 3L);
            passkey.setTransports("usb, internal,unknown-transport,,");
            when(systemConfigService.getSystemConfig()).thenReturn(config("https://example.com", "Demo Site"));
            when(userQueryService.getIdByUsername("demo")).thenReturn(10);
            when(userPasskeyMapper.listByUserId(10)).thenReturn(List.of(passkey));
            CredentialRepository repository = createService().buildRelyingParty().getCredentialRepository();

            Set<PublicKeyCredentialDescriptor> descriptors = repository.getCredentialIdsForUsername("demo");

            assertEquals(1, descriptors.size());
            PublicKeyCredentialDescriptor descriptor = descriptors.iterator().next();
            assertEquals(new ByteArray("credential".getBytes()), descriptor.getId());
            assertEquals(Set.of(AuthenticatorTransport.USB, AuthenticatorTransport.INTERNAL,
                            AuthenticatorTransport.of("unknown-transport")),
                    descriptor.getTransports().orElseThrow());
        }

        @Test
        @DisplayName("传输方式为空时描述符不含传输方式")
        void getCredentialIdsForUsername_blankTransports_noTransports() {
            UserPasskey passkey = passkey(10, new ByteArray("credential".getBytes()), 3L);
            passkey.setTransports("");
            when(systemConfigService.getSystemConfig()).thenReturn(config("https://example.com", "Demo Site"));
            when(userQueryService.getIdByUsername("demo")).thenReturn(10);
            when(userPasskeyMapper.listByUserId(10)).thenReturn(List.of(passkey));
            CredentialRepository repository = createService().buildRelyingParty().getCredentialRepository();

            PublicKeyCredentialDescriptor descriptor =
                    repository.getCredentialIdsForUsername("demo").iterator().next();

            assertTrue(descriptor.getTransports().orElseThrow().isEmpty());
        }

        @Test
        @DisplayName("用户名不存在时没有凭证和 userHandle")
        void unknownUsername_hasNoCredentialsAndNoUserHandle() {
            when(systemConfigService.getSystemConfig()).thenReturn(config("https://example.com", "Demo Site"));
            when(userQueryService.getIdByUsername("ghost")).thenReturn(null);
            CredentialRepository repository = createService().buildRelyingParty().getCredentialRepository();

            assertTrue(repository.getCredentialIdsForUsername("ghost").isEmpty());
            assertTrue(repository.getUserHandleForUsername("ghost").isEmpty());
        }

        @Test
        @DisplayName("userHandle 对应已存在用户时返回用户名，用户不存在时返回空")
        void getUsernameForUserHandle_resolvesExistingUsersOnly() {
            User user = new User();
            user.setUsername("demo");
            when(systemConfigService.getSystemConfig()).thenReturn(config("https://example.com", "Demo Site"));
            when(userQueryService.getById(10)).thenReturn(user);
            CredentialRepository repository = createService().buildRelyingParty().getCredentialRepository();

            assertEquals(Optional.of("demo"), repository.getUsernameForUserHandle(new ByteArray("10".getBytes())));
            assertTrue(repository.getUsernameForUserHandle(new ByteArray("11".getBytes())).isEmpty());
        }

        @Test
        @DisplayName("lookup 返回凭证公钥、用户句柄和签名计数")
        void lookup_matchingUserHandle_returnsRegisteredCredential() {
            ByteArray credentialId = new ByteArray("credential".getBytes());
            UserPasskey passkey = passkey(10, credentialId, 7L);
            when(systemConfigService.getSystemConfig()).thenReturn(config("https://example.com", "Demo Site"));
            when(userPasskeyMapper.findByCredentialId(credentialId.getBase64Url())).thenReturn(passkey);
            CredentialRepository repository = createService().buildRelyingParty().getCredentialRepository();

            RegisteredCredential credential =
                    repository.lookup(credentialId, new ByteArray("10".getBytes())).orElseThrow();

            assertEquals(credentialId, credential.getCredentialId());
            assertEquals(new ByteArray("10".getBytes()), credential.getUserHandle());
            assertEquals(new ByteArray(new byte[]{1, 2, 3}), credential.getPublicKeyCose());
            assertEquals(7L, credential.getSignatureCount());
        }

        @Test
        @DisplayName("lookup 凭证不存在时返回空")
        void lookup_unknownCredential_returnsEmpty() {
            when(systemConfigService.getSystemConfig()).thenReturn(config("https://example.com", "Demo Site"));
            CredentialRepository repository = createService().buildRelyingParty().getCredentialRepository();

            assertTrue(repository.lookup(new ByteArray("none".getBytes()), new ByteArray("10".getBytes())).isEmpty());
        }

        @Test
        @DisplayName("lookupAll 按凭证绑定用户生成 userHandle，凭证不存在时返回空集合")
        void lookupAll_usesBoundUserHandle() {
            ByteArray credentialId = new ByteArray("credential".getBytes());
            when(systemConfigService.getSystemConfig()).thenReturn(config("https://example.com", "Demo Site"));
            when(userPasskeyMapper.findByCredentialId(credentialId.getBase64Url()))
                    .thenReturn(passkey(10, credentialId, 7L));
            CredentialRepository repository = createService().buildRelyingParty().getCredentialRepository();

            Set<RegisteredCredential> found = repository.lookupAll(credentialId);

            assertEquals(1, found.size());
            RegisteredCredential credential = found.iterator().next();
            assertEquals(new ByteArray("10".getBytes()), credential.getUserHandle());
            assertEquals(7L, credential.getSignatureCount());
            assertTrue(repository.lookupAll(new ByteArray("none".getBytes())).isEmpty());
        }

    }

    @Nested
    @DisplayName("CredentialRepository")
    class CredentialRepositoryTest {

        @Test
        @DisplayName("根据用户名返回 userHandle")
        void getUserHandleForUsername_existingUser() {
            when(systemConfigService.getSystemConfig()).thenReturn(config("https://example.com", "Demo Site"));
            when(userQueryService.getIdByUsername("demo")).thenReturn(10);
            CredentialRepository repository = createService().buildRelyingParty().getCredentialRepository();

            Optional<ByteArray> userHandle = repository.getUserHandleForUsername("demo");

            assertTrue(userHandle.isPresent());
            assertEquals("10", new String(userHandle.get().getBytes()));
        }

        @Test
        @DisplayName("userHandle 非数字时不返回用户名")
        void getUsernameForUserHandle_invalidHandle() {
            when(systemConfigService.getSystemConfig()).thenReturn(config("https://example.com", "Demo Site"));
            CredentialRepository repository = createService().buildRelyingParty().getCredentialRepository();

            Optional<String> username = repository.getUsernameForUserHandle(new ByteArray("not-number".getBytes()));

            assertTrue(username.isEmpty());
        }

        @Test
        @DisplayName("凭证绑定用户和 userHandle 不一致时 lookup 返回空")
        void lookup_userHandleMismatch_shouldEmpty() {
            ByteArray credentialId = new ByteArray("credential".getBytes());
            UserPasskey passkey = new UserPasskey();
            passkey.setUserId(10);
            passkey.setCredentialId(credentialId.getBase64Url());
            when(systemConfigService.getSystemConfig()).thenReturn(config("https://example.com", "Demo Site"));
            when(userPasskeyMapper.findByCredentialId(credentialId.getBase64Url())).thenReturn(passkey);
            CredentialRepository repository = createService().buildRelyingParty().getCredentialRepository();

            assertFalse(repository.lookup(credentialId, new ByteArray("11".getBytes())).isPresent());
        }

        @Test
        @DisplayName("非法 credentialId 会被过滤")
        void getCredentialIdsForUsername_invalidCredentialId_shouldFilter() {
            UserPasskey passkey = new UserPasskey();
            passkey.setCredentialId("invalid credential id");
            when(systemConfigService.getSystemConfig()).thenReturn(config("https://example.com", "Demo Site"));
            when(userQueryService.getIdByUsername("demo")).thenReturn(10);
            when(userPasskeyMapper.listByUserId(10)).thenReturn(List.of(passkey));
            CredentialRepository repository = createService().buildRelyingParty().getCredentialRepository();

            assertTrue(repository.getCredentialIdsForUsername("demo").isEmpty());
        }

    }

    private static UserPasskey passkey(int userId, ByteArray credentialId, long signCount) {
        UserPasskey passkey = new UserPasskey();
        passkey.setUserId(userId);
        passkey.setCredentialId(credentialId.getBase64Url());
        passkey.setPublicKeyCose(new byte[]{1, 2, 3});
        passkey.setSignCount(signCount);
        return passkey;
    }

    private PasskeyRelyingPartyService createService() {
        return new PasskeyRelyingPartyService(systemConfigService, userPasskeyMapper, userQueryService);
    }

    private SystemConfigDTO config(String frontDomain, String siteName) {
        SystemConfigDTO config = new SystemConfigDTO();
        config.setFrontDomain(frontDomain);
        config.setSiteName(siteName);
        return config;
    }

}