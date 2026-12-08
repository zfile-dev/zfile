package im.zhaojun.zfile.core.net.rest.config;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.net.rest.enums.ProxyType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("代理配置验证")
class ProxyConfigTest {

    @ParameterizedTest(name = "enabled={0}, type={1}, host={2}, port={3} -> {4}")
    @CsvSource({
            "true, HTTP, 127.0.0.1, 8080, true",
            "false, HTTP, 127.0.0.1, 8080, false",
            "true, HTTP, '', 8080, false",
            "true, HTTP, 127.0.0.1, 0, false",
            "true, HTTP, 127.0.0.1, 70000, false",
            "true, NONE, 127.0.0.1, 8080, false"
    })
    @DisplayName("开启且类型、主机和端口都有效时才启用代理")
    void isEnabled_requiresCompleteEndpoint(boolean enabled, ProxyType type, String host, int port, boolean expected) {
        ProxyConfig config = ProxyConfig.builder()
                .enabled(enabled)
                .type(type)
                .host(host)
                .port(port)
                .build();

        assertThat(config.isEnabled()).isEqualTo(expected);
    }

    @ParameterizedTest(name = "username={0}, password={1} -> {2}")
    @CsvSource(nullValues = "null", value = {
            "user, pass, true",
            "null, null, false",
            "'', pass, false",
            "user, '', false"
    })
    @DisplayName("用户名和密码都非空时才携带代理认证")
    void hasCredential_requiresUsernameAndPassword(String username, String password, boolean expected) {
        ProxyConfig config = ProxyConfig.builder()
                .enabled(true)
                .type(ProxyType.HTTP)
                .host("127.0.0.1")
                .port(8080)
                .username(username)
                .password(password)
                .build();

        assertThat(config.hasCredential()).isEqualTo(expected);
    }

    @Test
    @DisplayName("友好地址为 host:port")
    void friendlyAddress_shouldReturnHostAndPort() {
        ProxyConfig config = ProxyConfig.builder()
                .enabled(true)
                .type(ProxyType.HTTP)
                .host("192.168.1.1")
                .port(3128)
                .build();

        assertThat(config.friendlyAddress()).isEqualTo("192.168.1.1:3128");
    }

    @ParameterizedTest
    @ValueSource(strings = {"HTTPS", "socks5", "direct"})
    @DisplayName("类型不是 NONE / HTTP / SOCKS 时报告代理参数无效，不当作不使用代理")
    void of_unknownType_shouldRejectInsteadOfDisablingProxy(String type) {
        BizException exception = assertThrows(BizException.class,
                () -> ProxyConfig.of(type, "127.0.0.1", 8080, null, null));

        assertThat(exception.getCode()).isEqualTo(ErrorCode.BIZ_NETWORK_PROXY_PARAM_INVALID.getCode());
    }

    @Test
    @DisplayName("类型忽略大小写和首尾空白")
    void of_typeWithCaseAndBlank_shouldParse() {
        ProxyConfig config = ProxyConfig.of(" socks ", "127.0.0.1", 1080, null, null);

        assertThat(config.getType()).isEqualTo(ProxyType.SOCKS);
        assertThat(config.isEnabled()).isTrue();
    }

}