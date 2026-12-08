package im.zhaojun.zfile.module.telemetry.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("匿名使用统计配置")
class TelemetryPropertiesTest {

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    @DisplayName("上报地址为空时关闭统计")
    void isReportEnabled_blankEndpoint_shouldDisableTelemetry(String endpoint) {
        TelemetryProperties properties = new TelemetryProperties();
        properties.setEndpoint(endpoint);

        assertFalse(properties.isReportEnabled());
    }

    @Test
    @DisplayName("关闭开关时即使配置了上报地址也不上报")
    void isReportEnabled_disabled_shouldNotReport() {
        TelemetryProperties properties = new TelemetryProperties();
        properties.setEnabled(false);

        assertFalse(properties.isReportEnabled());
    }

    @Test
    @DisplayName("开启且配置了上报地址时上报")
    void isReportEnabled_enabledWithEndpoint_shouldReport() {
        assertTrue(new TelemetryProperties().isReportEnabled());
    }

}