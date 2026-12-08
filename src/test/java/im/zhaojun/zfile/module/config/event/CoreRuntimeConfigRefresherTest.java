package im.zhaojun.zfile.module.config.event;

import im.zhaojun.zfile.core.filter.SecurityFilter;
import im.zhaojun.zfile.core.util.ClientIpUtils;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * core 层运行时配置推送测试
 *
 * @author zhaojun
 */
@DisplayName("core 层运行时配置推送测试")
class CoreRuntimeConfigRefresherTest {

    private SystemConfigService systemConfigService;

    private SecurityFilter securityFilter;

    private CoreRuntimeConfigRefresher refresher;

    @BeforeEach
    void setUp() {
        systemConfigService = mock(SystemConfigService.class);
        securityFilter = mock(SecurityFilter.class);
        refresher = new CoreRuntimeConfigRefresher(systemConfigService, securityFilter);
        ClientIpUtils.updateConfig(null, null);
    }

    @AfterEach
    void tearDown() {
        ClientIpUtils.updateConfig(null, null);
    }

    private SystemConfigDTO createConfig(String ipBlocklist, String uaBlocklist, String customClientIpHeaders) {
        SystemConfigDTO config = new SystemConfigDTO();
        config.setAccessIpBlocklist(ipBlocklist);
        config.setAccessUaBlocklist(uaBlocklist);
        config.setCustomClientIpHeaders(customClientIpHeaders);
        config.setTrustedProxyCidrs("127.0.0.1/32");
        return config;
    }

    @Nested
    @DisplayName("黑名单推送")
    class BlocklistPushTest {

        @Test
        @DisplayName("应用就绪时按行解析黑名单并推送给安全过滤器")
        void init_shouldParseAndPushBlocklists() {
            when(systemConfigService.getSystemConfig())
                    .thenReturn(createConfig("192.168.1.1\n172.16.0.0/16", "curl/*\n*bot*", null));

            refresher.init();

            verify(securityFilter).updateBlocklists(
                    List.of("192.168.1.1", "172.16.0.0/16"),
                    List.of("curl/*", "*bot*"));
        }

        @Test
        @DisplayName("配置变更事件应推送最新黑名单")
        void onConfigChanged_shouldPushLatestBlocklists() {
            SystemConfigDTO config = createConfig("10.0.0.1", null, null);

            refresher.onConfigChanged(new SystemConfigChangedEvent(this, config));

            verify(securityFilter).updateBlocklists(List.of("10.0.0.1"), Collections.emptyList());
        }

        @Test
        @DisplayName("空黑名单配置应推送空列表")
        void init_blankBlocklist_shouldPushEmptyLists() {
            when(systemConfigService.getSystemConfig()).thenReturn(createConfig("", null, null));

            refresher.init();

            verify(securityFilter).updateBlocklists(Collections.emptyList(), Collections.emptyList());
        }

    }

    @Nested
    @DisplayName("客户端 IP 请求头推送")
    class CustomHeaderPushTest {

        @Test
        @DisplayName("按行解析自定义请求头并推送生效")
        void init_shouldParseAndPushCustomHeaders() {
            when(systemConfigService.getSystemConfig())
                    .thenReturn(createConfig(null, null, "X-Client-Real-IP\n\n  X-Other-IP  \n"));

            refresher.init();

            HttpServletRequest request = mock(HttpServletRequest.class);
            when(request.getHeader("X-Other-IP")).thenReturn("1.2.3.4");
            when(request.getRemoteAddr()).thenReturn("127.0.0.1");
            assertEquals("1.2.3.4", ClientIpUtils.getClientIp(request));
        }

        @Test
        @DisplayName("可信代理未配置请求头时使用 TCP 对端地址")
        void init_blankCustomHeaders_shouldUseRemoteAddressAsClientIp() {
            when(systemConfigService.getSystemConfig()).thenReturn(createConfig(null, null, " \n "));

            refresher.init();

            HttpServletRequest request = mock(HttpServletRequest.class);
            when(request.getRemoteAddr()).thenReturn("127.0.0.1");
            assertEquals("127.0.0.1", ClientIpUtils.getClientIp(request));
        }

    }

}