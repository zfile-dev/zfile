package im.zhaojun.zfile.module.telemetry.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("匿名使用统计上报器")
class TelemetryReporterTest {

    @Test
    @DisplayName("连续失败按一小时三小时正常周期退避")
    void retryDelayMillis_consecutiveFailuresUseBackoff() {
        TelemetryReporter reporter = new TelemetryReporter();
        Duration interval = Duration.ofHours(6);

        assertEquals(Duration.ofHours(1).toMillis(), reporter.retryDelayMillis(1, interval));
        assertEquals(Duration.ofHours(3).toMillis(), reporter.retryDelayMillis(2, interval));
        assertEquals(interval.toMillis(), reporter.retryDelayMillis(3, interval));

        reporter.destroy();
    }

}