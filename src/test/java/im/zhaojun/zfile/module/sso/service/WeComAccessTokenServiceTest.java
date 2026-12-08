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
import org.springframework.web.client.RestClientResponseException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("企业微信 access_token 获取")
class WeComAccessTokenServiceTest {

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
    @DisplayName("gettoken 返回 5xx 时报第三方服务失败，提示状态码并保留原始异常")
    void get_serverError_reportsStatusWithCause() {
        backend.on("GET", WeComAccessTokenService.API_BASE + "/cgi-bin/gettoken",
                request -> new Reply(502, "{\"message\":\"bad gateway\"}"));
        SsoConfig config = new SsoConfig();
        config.setWeworkCorpId("corp-id");
        config.setWeworkAgentId("1000002");
        config.setWeworkCorpSecret("fixture+secret");

        ErrorPageBizException e = assertThrows(ErrorPageBizException.class,
                () -> new WeComAccessTokenService().get(config));

        assertEquals(ErrorCode.SYSTEM_ERROR.getCode(), e.getCode());
        assertEquals("企业微信 access_token 获取失败（HTTP 502）", e.getMessage());
        assertInstanceOf(RestClientResponseException.class, e.getCause());
        assertEquals("fixture+secret", backend.requests().getFirst().query("corpsecret"));
    }

}