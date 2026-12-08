package im.zhaojun.zfile.module.sso.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.ErrorPageBizException;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupportTestHook;
import im.zhaojun.zfile.module.sso.model.entity.SsoConfig;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend.Reply;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.RestClientResponseException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("企业微信身份认证")
class WeComIdentityServiceTest {

    @Mock
    private WeComAccessTokenService accessTokenService;

    private ScriptedHttpBackend backend;

    private RestClientSupportTestHook.Restore restore;

    @BeforeEach
    void setUp() {
        backend = new ScriptedHttpBackend();
        restore = RestClientSupportTestHook.replaceManager(backend.restClientManager());
    }

    @AfterEach
    void tearDown() {
        restore.close();
    }

    @Test
    @DisplayName("身份接口返回 4xx 时报第三方服务失败，提示状态码并保留原始异常")
    void authenticate_userInfoClientError_reportsStatusWithCause() {
        SsoConfig config = new SsoConfig();
        when(accessTokenService.get(config)).thenReturn("access-token");
        backend.on("GET", WeComAccessTokenService.API_BASE + "/cgi-bin/auth/getuserinfo",
                request -> new Reply(403, "{\"message\":\"forbidden\"}"));
        WeComIdentityService service = new WeComIdentityService(accessTokenService, new ExternalIdentityFieldExtractor());

        ErrorPageBizException e = assertThrows(ErrorPageBizException.class,
                () -> service.authenticate(config, null, "fixture+code", "https://zfile/callback"));

        assertEquals(ErrorCode.SYSTEM_ERROR.getCode(), e.getCode());
        assertEquals("企业微信认证失败（HTTP 403），请检查企业微信应用配置", e.getMessage());
        assertInstanceOf(RestClientResponseException.class, e.getCause());
        assertEquals("fixture+code", backend.requests().getFirst().query("code"));
    }

}