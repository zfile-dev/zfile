package im.zhaojun.zfile.module.storage.oauth2.service;

import im.zhaojun.zfile.core.config.ZFileProperties;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.storage.model.request.OAuth2AuthorizeRequest;
import im.zhaojun.zfile.module.storage.model.result.OAuth2AuthorizationResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OAuth2AuthorizationSessionServiceTest {

    private static final String REDIRECT = "http://localhost:18998/onedrive/callback";

    private final Instant now = Instant.parse("2026-11-02T00:00:00Z");

    private OAuth2AuthorizationSessionService sessions;

    private OneDriveOAuth2ServiceImpl provider;

    @BeforeEach
    void setUp() {
        sessions = new OAuth2AuthorizationSessionService(Clock.fixed(now, ZoneOffset.UTC));
        provider = new OneDriveOAuth2ServiceImpl();
        ZFileProperties properties = new ZFileProperties();
        properties.getOnedrive().setClientId("default-client");
        properties.getOnedrive().setClientSecret("default-secret");
        properties.getOnedrive().setRedirectUri(REDIRECT);
        properties.getOnedrive().setScope("files.read offline_access");
        ReflectionTestUtils.setField(provider, "zFileProperties", properties);
    }

    @Test
    void createsDistinctOpaqueStatesAndRetainsResolvedApplication() {
        OAuth2AuthorizeRequest request = request("onedrive");
        OAuth2AuthorizationResult first = sessions.create(request, "admin", provider);
        OAuth2AuthorizationResult second = sessions.create(request, "admin", provider);
        assertNotEquals(first.state(), second.state());
        assertTrue(first.authorizationUrl().contains("state=" + first.state()));
        assertFalse(first.authorizationUrl().contains(IOAuth2Service.encodeState("default-client", "default-secret", REDIRECT)));
        var code = sessions.consume(first.state(), "onedrive", "admin", callback(first, "a%2Bb%2Fc"));
        assertEquals("a+b/c", code.code());
        assertEquals("default-client", code.clientId());
        assertEquals("default-secret", code.clientSecret());
        assertEquals(REDIRECT, code.redirectUri());
        assertThrows(BizException.class, () -> sessions.consume(first.state(), "onedrive", "admin", callback(first, "next")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"owner", "provider", "state", "address", "fragment", "duplicate", "error"})
    void rejectsMismatchedResultsWithoutConsumingSession(String mismatch) {
        OAuth2AuthorizationResult auth = sessions.create(request("onedrive"), "admin", provider);
        String callback = switch (mismatch) {
            case "state" -> callback(auth, "code").replace(auth.state(), "other");
            case "address" -> callback(auth, "code").replace("localhost", "example.org");
            case "fragment" -> callback(auth, "code") + "#unexpected";
            case "duplicate" -> callback(auth, "code") + "&code=second";
            case "error" -> callback(auth, "code") + "&error=access_denied";
            default -> callback(auth, "code");
        };
        assertThrows(BizException.class, () -> sessions.consume(auth.state(),
                mismatch.equals("provider") ? "google-drive" : "onedrive",
                mismatch.equals("owner") ? "other-admin" : "admin", callback));
        assertEquals("fresh", sessions.consume(auth.state(), "onedrive", "admin", callback(auth, "fresh")).code());
    }

    @Test
    void acceptsEmptyFragmentWithoutChangingTokenExchangeRedirectUri() {
        var auth = sessions.create(request("onedrive"), "admin", provider);
        var result = sessions.consume(auth.state(), "onedrive", "admin", callback(auth, "fragment-code") + "#");
        assertEquals("fragment-code", result.code());
        assertEquals(REDIRECT, result.redirectUri());
    }

    @Test
    void expiresAtDeadline() {
        Clock clock = mock(Clock.class);
        when(clock.instant()).thenReturn(now);
        sessions = new OAuth2AuthorizationSessionService(clock);
        OAuth2AuthorizationResult auth = sessions.create(request("onedrive"), "admin", provider);
        when(clock.instant()).thenReturn(now.plusSeconds(600));
        assertThrows(BizException.class, () -> sessions.consume(auth.state(), "onedrive", "admin", callback(auth, "code")));
    }

    @Test
    void onlyOneConcurrentExchangeCanConsumeSession() throws Exception {
        OAuth2AuthorizationResult auth = sessions.create(request("onedrive"), "admin", provider);
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var task = (java.util.concurrent.Callable<Boolean>) () -> {
                assertTrue(start.await(2, TimeUnit.SECONDS));
                try {
                    sessions.consume(auth.state(), "onedrive", "admin", callback(auth, "code"));
                    return true;
                } catch (BizException ignored) {
                    return false;
                }
            };
            var first = executor.submit(task);
            var second = executor.submit(task);
            start.countDown();
            assertNotEquals(first.get(2, TimeUnit.SECONDS), second.get(2, TimeUnit.SECONDS));
        }
    }

    @Test
    void baiduAcceptsRawCodeAndRejectsUrl() {
        BaiduNetdiskOAuth2ServiceImpl baidu = new BaiduNetdiskOAuth2ServiceImpl();
        ZFileProperties properties = new ZFileProperties();
        properties.getBaiduNetdisk().setClientId("app-key");
        properties.getBaiduNetdisk().setClientSecret("secret-key");
        properties.getBaiduNetdisk().setRedirectUri("oob");
        ReflectionTestUtils.setField(baidu, "zFileProperties", properties);
        var auth = sessions.create(request("baidu-netdisk"), "admin", baidu);
        assertThrows(BizException.class, () -> sessions.consume(auth.state(), "baidu-netdisk", "admin", "https://example.org/?code=abc"));
        var result = sessions.consume(auth.state(), "baidu-netdisk", "admin", "  8f2d4a613c095b7e2d6c8140a37b952  ");
        assertEquals("8f2d4a613c095b7e2d6c8140a37b952", result.code());
        assertEquals("oob", result.redirectUri());
    }

    @Test
    void retainsCustomRedirectQueryAndApplicationSnapshot() {
        var request = request("onedrive");
        request.setClientId("custom-client");
        request.setClientSecret("custom::secret");
        request.setRedirectUri("https://files.example.org/onedrive/callback?tenant=one");
        var auth = sessions.create(request, "admin", provider);
        request.setClientSecret("changed-secret");
        String callback = auth.redirectUri() + "&code=token-code&state=" + auth.state();
        assertThrows(BizException.class, () -> sessions.consume(auth.state(), "onedrive", "admin", callback.replace("tenant=one", "tenant=two")));
        var result = sessions.consume(auth.state(), "onedrive", "admin", callback);
        assertEquals("custom::secret", result.clientSecret());
        assertEquals("tenant=one", URI.create(result.redirectUri()).getQuery());
    }

    private OAuth2AuthorizeRequest request(String type) {
        var request = new OAuth2AuthorizeRequest();
        request.setType(type);
        return request;
    }

    private String callback(OAuth2AuthorizationResult auth, String code) {
        return auth.redirectUri() + "?code=" + code + "&state=" + auth.state();
    }

}