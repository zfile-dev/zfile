package im.zhaojun.zfile.module.diagnostic.controller;

import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.diagnostic.model.request.InspectClientIpRequest;
import im.zhaojun.zfile.module.diagnostic.model.result.ClientIpInspectionResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("请求诊断 Controller")
class RequestDiagnosticControllerTest {

    @Test
    @DisplayName("可信代理无转发请求头时以 TCP 对端作为客户端 IP")
    void inspectClientIp_trustedProxyWithoutHeader_shouldShowRemoteAddressFallback() {
        MockHttpServletRequest httpRequest = new MockHttpServletRequest();
        httpRequest.setRemoteAddr("127.0.0.1");
        RequestDiagnosticController controller = new RequestDiagnosticController(httpRequest);
        InspectClientIpRequest request = new InspectClientIpRequest();
        request.setCustomClientIpHeaders("X-Forwarded-For");
        request.setTrustedProxyCidrs("0.0.0.0/0");

        AjaxJson<ClientIpInspectionResult> result = controller.inspectClientIp(request);

        assertEquals("127.0.0.1", result.getData().clientIp());
        assertTrue(result.getData().trustedProxy());
        assertNull(result.getData().forwardedAddress());
    }

    @Test
    @DisplayName("返回合并多值后的请求头 JSON")
    void headers_multiValueHeader() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Test", "alpha");
        request.addHeader("X-Test", "beta");
        RequestDiagnosticController controller = new RequestDiagnosticController(request);

        AjaxJson<String> result = controller.headers();

        assertTrue(result.getData().contains("\"X-Test\""));
        assertTrue(result.getData().contains("\"alpha,beta\""));
    }

}