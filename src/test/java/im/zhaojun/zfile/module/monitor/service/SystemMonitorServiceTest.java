package im.zhaojun.zfile.module.monitor.service;

import im.zhaojun.zfile.module.monitor.model.enums.MonitorTrendRange;
import im.zhaojun.zfile.module.monitor.model.result.MonitorTrendPoint;
import im.zhaojun.zfile.module.monitor.model.result.ProcessInfoResult;
import im.zhaojun.zfile.module.monitor.model.result.SystemInfoResult;
import im.zhaojun.zfile.module.monitor.model.result.SystemMonitorResult;
import im.zhaojun.zfile.module.monitor.scheduler.MonitorDataCollector;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import oshi.SystemInfo;
import oshi.hardware.CentralProcessor;
import oshi.hardware.GlobalMemory;
import oshi.hardware.HardwareAbstractionLayer;
import oshi.software.os.NetworkParams;
import oshi.software.os.OperatingSystem;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link SystemMonitorService} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("SystemMonitorService 单元测试")
class SystemMonitorServiceTest {

    @Test
    @DisplayName("采集可用时当前指标取最近一次采样，总内存取 OSHI")
    void getMonitorInfo_availableUsesLatestSample() {
        SystemInfo systemInfo = mockSystemInfo();
        MonitorDataCollector collector = mock(MonitorDataCollector.class);
        when(collector.isMonitorAvailable()).thenReturn(true);
        when(collector.getLatestSample()).thenReturn(createTrendPoint());
        when(collector.getSystemInfo()).thenReturn(systemInfo);
        SystemMonitorService service = new SystemMonitorService(collector);

        SystemMonitorResult result = service.getMonitorInfo();

        SystemInfoResult system = result.getSystem();
        assertEquals(23.5, system.getCpuUsage());
        assertEquals(16_000L, system.getTotalMemory());
        assertEquals(6_400L, system.getUsedMemory());
        assertEquals(40.0, system.getMemoryUsage());
        assertEquals(3.5, result.getProcess().getProcessCpuUsage());
        assertEquals(1000L, result.getProcess().getProcessMemory());
        assertEquals(120L, result.getNetwork().getUploadSpeed());
        assertEquals(340L, result.getNetwork().getDownloadSpeed());
    }

    @Test
    @DisplayName("监控提示列出当前被 Windows 拒绝读取的指标，指标恢复后清除提示")
    void getMonitorInfo_reportsDeniedMetricsUntilRecovery() {
        MonitorTrendPoint denied = new MonitorTrendPoint();
        denied.getAccessDeniedMetrics().addAll(List.of("进程 CPU", "网络流量"));
        MonitorDataCollector collector = mock(MonitorDataCollector.class);
        when(collector.getLatestSample()).thenReturn(denied, new MonitorTrendPoint());
        SystemMonitorService service = new SystemMonitorService(collector);

        String warning = service.getMonitorInfo().getSamplingWarning();
        assertTrue(warning.contains("进程 CPU、网络流量"));
        assertTrue(warning.contains("运行日志"));
        assertNull(service.getMonitorInfo().getSamplingWarning());
    }

    @Test
    @DisplayName("采集不可用时不访问 OSHI，依赖采样或 OSHI 的字段为 null")
    void getMonitorInfo_unavailableReturnsNullForMissingValues() {
        MonitorDataCollector collector = mock(MonitorDataCollector.class);
        when(collector.isMonitorAvailable()).thenReturn(false);
        SystemMonitorService service = new SystemMonitorService(collector);

        SystemMonitorResult result = service.getMonitorInfo();

        SystemInfoResult system = result.getSystem();
        assertNull(system.getHostName());
        assertNull(system.getCpuModel());
        assertNull(system.getCpuUsage());
        assertNull(system.getTotalMemory());
        assertNull(system.getUsedMemory());
        assertNull(system.getMemoryUsage());
        assertNull(system.getSystemUptime());
        ProcessInfoResult process = result.getProcess();
        assertNull(process.getProcessCpuUsage());
        assertNull(process.getProcessMemory());
        assertNull(result.getNetwork().getUploadSpeed());
        assertNull(result.getNetwork().getDownloadSpeed());
        verify(collector, never()).getSystemInfo();
    }

    @Nested
    @DisplayName("getTrend 按范围选择 buffer 与裁剪")
    class GetTrend {

        @Test
        @DisplayName("range=recent 走 recentBuffer 不走 historyBuffer")
        void getTrend_recentUsesRecentBuffer() {
            MonitorDataCollector collector = mock(MonitorDataCollector.class);
            List<MonitorTrendPoint> recent = List.of(pointAt(1000L));
            when(collector.getRecentTrend()).thenReturn(recent);
            SystemMonitorService service = new SystemMonitorService(collector);

            List<MonitorTrendPoint> result = service.getTrend(MonitorTrendRange.RECENT);

            assertEquals(recent, result);
            verify(collector).getRecentTrend();
            verifyNoMoreInteractions(collector);
        }

        @Test
        @DisplayName("range=all 走 historyBuffer 全量")
        void getTrend_allReturnsFullHistory() {
            MonitorDataCollector collector = mock(MonitorDataCollector.class);
            List<MonitorTrendPoint> history = new ArrayList<>(List.of(pointAt(1000L), pointAt(2000L)));
            when(collector.getHistoryTrend()).thenReturn(history);
            SystemMonitorService service = new SystemMonitorService(collector);

            List<MonitorTrendPoint> result = service.getTrend(MonitorTrendRange.ALL);

            assertEquals(2, result.size());
            assertEquals(1000L, result.get(0).getTime());
            assertEquals(2000L, result.get(1).getTime());
        }

        @Test
        @DisplayName("range=1h 以历史最后一点为参照裁剪近 1 小时子区间")
        void getTrend_hour1SlicesByWindow() {
            long latest = 10_000_000L;
            long oneHourMs = 3_600_000L;
            MonitorDataCollector collector = mock(MonitorDataCollector.class);
            // 三个点：超出 1h、恰好边界、窗口内
            List<MonitorTrendPoint> history = new ArrayList<>(List.of(
                    pointAt(latest - oneHourMs - 1),
                    pointAt(latest - oneHourMs),
                    pointAt(latest)));
            when(collector.getHistoryTrend()).thenReturn(history);
            SystemMonitorService service = new SystemMonitorService(collector);

            List<MonitorTrendPoint> result = service.getTrend(MonitorTrendRange.HOUR_1);

            assertEquals(2, result.size());
            assertEquals(latest - oneHourMs, result.get(0).getTime());
            assertEquals(latest, result.get(1).getTime());
        }

        @Test
        @DisplayName("historyBuffer 为空时返回空列表")
        void getTrend_emptyHistoryReturnsEmpty() {
            MonitorDataCollector collector = mock(MonitorDataCollector.class);
            when(collector.getHistoryTrend()).thenReturn(new ArrayList<>());
            SystemMonitorService service = new SystemMonitorService(collector);

            List<MonitorTrendPoint> result = service.getTrend(MonitorTrendRange.HOUR_6);

            assertTrue(result.isEmpty());
        }

    }

    private MonitorTrendPoint pointAt(long time) {
        MonitorTrendPoint point = new MonitorTrendPoint();
        point.setTime(time);
        return point;
    }

    private MonitorTrendPoint createTrendPoint() {
        MonitorTrendPoint point = new MonitorTrendPoint();
        point.setTime(1L);
        point.setCpuUsage(23.5);
        point.setMemoryUsage(40.0);
        point.setSystemMemory(6_400L);
        point.setNetworkUploadSpeed(120L);
        point.setNetworkDownloadSpeed(340L);
        point.setProcessCpuUsage(3.5);
        point.setProcessMemoryUsage(5.5);
        point.setProcessMemory(1000L);
        return point;
    }

    /**
     * 只返回系统信息查询必需的非空对象；可用内存未打桩（为 0），若按 OSHI 重算内存占用会与采样值不同。
     */
    private SystemInfo mockSystemInfo() {
        OperatingSystem os = mock(OperatingSystem.class);
        when(os.getVersionInfo()).thenReturn(new OperatingSystem.OSVersionInfo("6.8", null, null));
        when(os.getNetworkParams()).thenReturn(mock(NetworkParams.class));
        CentralProcessor processor = mock(CentralProcessor.class);
        when(processor.getProcessorIdentifier()).thenReturn(new CentralProcessor.ProcessorIdentifier(
                "vendor", "Test CPU", "6", "1", "1", "id", true));
        GlobalMemory memory = mock(GlobalMemory.class);
        when(memory.getTotal()).thenReturn(16_000L);
        HardwareAbstractionLayer hardware = mock(HardwareAbstractionLayer.class);
        when(hardware.getProcessor()).thenReturn(processor);
        when(hardware.getMemory()).thenReturn(memory);
        SystemInfo systemInfo = mock(SystemInfo.class);
        when(systemInfo.getOperatingSystem()).thenReturn(os);
        when(systemInfo.getHardware()).thenReturn(hardware);
        return systemInfo;
    }

}