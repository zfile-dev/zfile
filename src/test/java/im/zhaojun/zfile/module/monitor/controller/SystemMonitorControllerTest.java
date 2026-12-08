package im.zhaojun.zfile.module.monitor.controller;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.monitor.model.enums.MonitorTrendRange;
import im.zhaojun.zfile.module.monitor.service.BuildInfoProvider;
import im.zhaojun.zfile.module.monitor.service.DockerMetadataService;
import im.zhaojun.zfile.module.monitor.service.SystemMonitorService;
import im.zhaojun.zfile.module.monitor.service.SystemMonitorStreamService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@DisplayName("系统监控 Controller")
class SystemMonitorControllerTest {

    private final SystemMonitorService systemMonitorService = mock(SystemMonitorService.class);

    private final SystemMonitorController controller = new SystemMonitorController(systemMonitorService,
            mock(SystemMonitorStreamService.class), mock(DockerMetadataService.class), mock(BuildInfoProvider.class));

    @ParameterizedTest
    @CsvSource({"6h, HOUR_6", "ALL, ALL", "recent, RECENT"})
    @DisplayName("trend 端点按 range 查询对应时间范围，range 大小写不敏感")
    void getMonitorTrend_range_queriesMatchingRange(String range, MonitorTrendRange expected) {
        controller.getMonitorTrend(range, null, null);

        verify(systemMonitorService).getTrend(expected);
    }

    @ParameterizedTest
    @CsvSource(value = {"1000, 2000", "1000, null", "null, 2000"}, nullValues = "null")
    @DisplayName("trend 端点传入 start 或 end 时按自定义区间查询，忽略 range")
    void getMonitorTrend_customRange_queriesCustomRange(Long start, Long end) {
        controller.getMonitorTrend("recent", start, end);

        verify(systemMonitorService).getTrend(start, end);
    }

    @ParameterizedTest
    @CsvSource(value = {"7d, null, null", "recent, 2000, 1000"}, nullValues = "null")
    @DisplayName("trend 端点 range 无效或起始时间晚于结束时间时报参数错误且不查询")
    void getMonitorTrend_invalidRequest_rejected(String range, Long start, Long end) {
        BizException ex = assertThrows(BizException.class, () -> controller.getMonitorTrend(range, start, end));

        assertEquals(ErrorCode.BIZ_BAD_REQUEST.getCode(), ex.getCode());
        verifyNoInteractions(systemMonitorService);
    }

}