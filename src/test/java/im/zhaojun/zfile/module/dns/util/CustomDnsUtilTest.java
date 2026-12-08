package im.zhaojun.zfile.module.dns.util;

import im.zhaojun.zfile.core.net.rest.config.RestClientProfile;
import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.module.dns.enums.DnsModeEnum;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@DisplayName("按 DNS 模式发送请求")
class CustomDnsUtilTest {

    private static final String DOMAIN = "api.zfile-test.invalid";

    private MockRestServiceServer server;

    private RestClientHandle handle;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();
        handle = new RestClientHandle(restClient, RestClientProfile.builder().build(), profile -> restClient);
    }

    @Test
    @DisplayName("系统 DNS 模式下 GET 请求 https 地址并返回响应体")
    void get_systemModeReturnsBody() {
        server.expect(once(), requestTo("https://" + DOMAIN + "/v1/ping"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("pong", MediaType.TEXT_PLAIN));

        String body = CustomDnsUtil.requestWithConfiguredDns(DOMAIN, "/v1/ping", handle, DnsModeEnum.SYSTEM, null);

        assertEquals("pong", body);
        server.verify();
    }

    @Test
    @DisplayName("系统 DNS 请求失败时返回 null 而不抛异常")
    void get_systemFailureReturnsNull() {
        server.expect(once(), requestTo("https://" + DOMAIN + "/v1/ping")).andRespond(withServerError());

        assertNull(CustomDnsUtil.requestWithConfiguredDns(DOMAIN, "/v1/ping", handle, DnsModeEnum.SYSTEM, null));
        server.verify();
    }

    @Test
    @DisplayName("非自定义模式即使配置了 DNS 服务器也只走系统 DNS")
    void get_systemModeIgnoresDnsServer() {
        server.expect(once(), requestTo("https://" + DOMAIN + "/p")).andRespond(withSuccess("ok", MediaType.TEXT_PLAIN));

        assertEquals("ok", CustomDnsUtil.requestWithConfiguredDns(DOMAIN, "/p", handle, DnsModeEnum.SYSTEM, "8.8.8.8"));
        server.verify();
    }

    @Test
    @DisplayName("自定义模式但 DNS 服务器为空白时直接走系统 DNS")
    void get_customModeWithBlankServerUsesSystem() {
        server.expect(once(), requestTo("https://" + DOMAIN + "/p")).andRespond(withSuccess("ok", MediaType.TEXT_PLAIN));

        assertEquals("ok", CustomDnsUtil.requestWithConfiguredDns(DOMAIN, "/p", handle, DnsModeEnum.CUSTOM, "  "));
        server.verify();
    }

    @Test
    @DisplayName("自定义 DNS 无法解析时回退到系统 DNS 句柄")
    void get_customDnsFailureFallsBackToSystem() {
        server.expect(once(), requestTo("https://" + DOMAIN + "/p")).andRespond(withSuccess("fallback", MediaType.TEXT_PLAIN));

        String body = CustomDnsUtil.requestWithConfiguredDns(DOMAIN, "/p", handle, DnsModeEnum.CUSTOM, "127.0.0.1:1");

        assertEquals("fallback", body);
        server.verify();
    }

    @Test
    @DisplayName("POST 以 JSON 内容类型发送请求体")
    void post_sendsJsonBody() {
        server.expect(once(), requestTo("https://" + DOMAIN + "/report"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Content-Type", "application/json"))
                .andExpect(content().string("{\"a\":1}"))
                .andRespond(withSuccess("done", MediaType.TEXT_PLAIN));

        String body = CustomDnsUtil.requestPostJsonWithConfiguredDns(
                DOMAIN, "/report", "{\"a\":1}", handle, DnsModeEnum.SYSTEM, null);

        assertEquals("done", body);
        server.verify();
    }

    @Test
    @DisplayName("POST 在自定义 DNS 无法解析后回退系统 DNS，系统 DNS 也失败时返回 null")
    void post_fallbackThenFailureReturnsNull() {
        server.expect(once(), requestTo("https://" + DOMAIN + "/report")).andRespond(withServerError());

        String body = CustomDnsUtil.requestPostJsonWithConfiguredDns(
                DOMAIN, "/report", "{}", handle, DnsModeEnum.CUSTOM, "127.0.0.1:1");

        assertNull(body);
        server.verify();
    }

}