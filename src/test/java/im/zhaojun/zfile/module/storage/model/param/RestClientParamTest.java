package im.zhaojun.zfile.module.storage.model.param;

import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.net.rest.config.RestClientProfile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * {@link RestClientParam} 单元测试。
 * <p>
 * {@code RestClientParam} 通过 {@code proxyId} 引用代理池；{@code applyTo} 只负责超时，
 * 代理配置由调用方注入。
 *
 * @author zhaojun
 */
@DisplayName("RestClientParam 单元测试")
class RestClientParamTest {

    @Test
    @DisplayName("applyTo 只写入连接/读取超时, 不触碰代理配置")
    void applyTo_shouldOnlySetTimeout_notProxy() {
        RestClientParam param = new RestClientParam();
        ReflectionTestUtils.setField(param, "connectTimeoutSecond", 7);
        ReflectionTestUtils.setField(param, "readTimeoutSecond", 13);

        RestClientProfile.RestClientProfileBuilder builder = RestClientProfile.builder();
        param.applyTo(builder);
        RestClientProfile profile = builder.build();

        assertEquals(Duration.ofSeconds(7), profile.getConnectTimeout());
        assertEquals(Duration.ofSeconds(13), profile.getReadTimeout());
        // applyTo 只负责超时，代理由 AbstractProxyTransferService#applyNetworkProxy 单独注入。
        // 因此此处应为默认禁用配置。
        ProxyConfig proxyConfig = profile.getProxyConfig();
        assertFalse(proxyConfig.isEnabled());
    }

    @Test
    @DisplayName("applyTo 在超时为空时保留 Profile 默认超时")
    void applyTo_nullTimeout_shouldKeepDefault() {
        RestClientParam param = new RestClientParam();

        RestClientProfile.RestClientProfileBuilder builder = RestClientProfile.builder();
        param.applyTo(builder);
        RestClientProfile profile = builder.build();

        assertEquals(RestClientProfile.DEFAULT_CONNECT_TIMEOUT, profile.getConnectTimeout());
        assertEquals(RestClientProfile.DEFAULT_READ_TIMEOUT, profile.getReadTimeout());
    }

}