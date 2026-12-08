package im.zhaojun.zfile.module.monitor.scheduler;

import com.sun.jna.LastErrorException;
import im.zhaojun.zfile.module.monitor.model.result.MonitorTrendPoint;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import oshi.SystemInfo;
import oshi.hardware.CentralProcessor;
import oshi.hardware.GlobalMemory;
import oshi.hardware.HardwareAbstractionLayer;
import oshi.hardware.NetworkIF;
import oshi.software.os.OSProcess;
import oshi.software.os.OperatingSystem;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("监控数据采集器")
class MonitorDataCollectorTest {

    private static final long START_TIME = 1_000_000L;

    private final AtomicLong clock = new AtomicLong(START_TIME);

    private final CentralProcessor processor = mock(CentralProcessor.class);

    private final GlobalMemory memory = mock(GlobalMemory.class);

    private final OperatingSystem os = mock(OperatingSystem.class);

    private final OSProcess process = mock(OSProcess.class);

    /**
     * 创建使用 mock OSHI 并已完成初始化的采集器：CPU 负载 12.345%，总内存 3000、可用 1000，进程 PID 42、驻留内存 1000。
     */
    private MonitorDataCollector mockedCollector() {
        HardwareAbstractionLayer hardware = mock(HardwareAbstractionLayer.class);
        when(hardware.getProcessor()).thenReturn(processor);
        when(hardware.getMemory()).thenReturn(memory);
        when(hardware.getNetworkIFs()).thenReturn(List.of(mock(NetworkIF.class)));
        when(processor.getSystemCpuLoadTicks()).thenReturn(new long[0]);
        when(processor.getSystemCpuLoadBetweenTicks(any())).thenReturn(0.12345);
        when(processor.getLogicalProcessorCount()).thenReturn(1);
        when(memory.getTotal()).thenReturn(3000L);
        when(memory.getAvailable()).thenReturn(1000L);
        when(process.getResidentSetSize()).thenReturn(1000L);
        when(os.getProcessId()).thenReturn(42);
        SystemInfo systemInfo = new SystemInfo() {
            @Override
            public HardwareAbstractionLayer getHardware() {
                return hardware;
            }

            @Override
            public OperatingSystem getOperatingSystem() {
                return os;
            }
        };
        MonitorDataCollector collector = new MonitorDataCollector(() -> systemInfo, clock::get, null);
        collector.init();
        return collector;
    }

    private void collectAt(MonitorDataCollector collector, long offsetMillis) {
        clock.set(START_TIME + offsetMillis);
        collector.collect();
    }

    @Nested
    @DisplayName("recentBuffer 容量与 FIFO")
    class RecentBuffer {

        @Test
        @DisplayName("近期缓冲保留 120 个采样点并 FIFO 淘汰")
        void addTrendPoint_recentCapacityIs120AndFifo() {
            MonitorDataCollector collector = new MonitorDataCollector();

            for (long i = 1; i <= 121; i++) {
                collector.addTrendPoint(point(i * 5000L, i));
            }

            List<MonitorTrendPoint> recent = collector.getRecentTrend();
            assertEquals(120, recent.size());
            assertEquals(10000L, recent.get(0).getTime());
            assertEquals(605000L, recent.getLast().getTime());
        }

        @Test
        @DisplayName("getRecentTrend 返回快照而不是内部队列")
        void getRecentTrend_returnSnapshot() {
            MonitorDataCollector collector = new MonitorDataCollector();
            collector.addTrendPoint(point(5000L, 1));

            collector.getRecentTrend().clear();

            assertEquals(1, collector.getRecentTrend().size());
        }

    }

    @Nested
    @DisplayName("historyBuffer 聚合与容量")
    class HistoryBuffer {

        @Test
        @DisplayName("窗口内多点平均聚合为 1 个历史点（含网络速率）")
        void historyBuffer_averageAggregation() {
            MonitorDataCollector collector = new MonitorDataCollector();

            // 3 个点：CPU=10/20/30，内存=40/50/60，上行=100/200/300，下行=10/20/30
            collector.addTrendPoint(fullPoint(0L, 10.0, 40.0, 100L, 10L, 1.0, 2.0, 1000L));
            collector.addTrendPoint(fullPoint(30000L, 20.0, 50.0, 200L, 20L, 3.0, 4.0, 2000L));
            collector.addTrendPoint(fullPoint(60000L, 30.0, 60.0, 300L, 30L, 5.0, 6.0, 3000L));

            List<MonitorTrendPoint> history = collector.getHistoryTrend();
            assertEquals(1, history.size());
            MonitorTrendPoint aggregated = history.get(0);
            // 聚合时间戳取窗口内最后一点时间
            assertEquals(60000L, aggregated.getTime());
            // 算术平均
            assertEquals(20.0, aggregated.getCpuUsage());
            assertEquals(50.0, aggregated.getMemoryUsage());
            assertEquals(200L, aggregated.getNetworkUploadSpeed());
            assertEquals(20L, aggregated.getNetworkDownloadSpeed());
            assertEquals(3.0, aggregated.getProcessCpuUsage());
            assertEquals(4.0, aggregated.getProcessMemoryUsage());
            assertEquals(2000L, aggregated.getProcessMemory());
        }

        @Test
        @DisplayName("历史窗口忽略缺失指标并保留真实零值")
        void aggregateOnlyAvailableValues() {
            MonitorDataCollector collector = new MonitorDataCollector();
            MonitorTrendPoint first = new MonitorTrendPoint();
            first.setTime(0L);
            first.setCpuUsage(60.0);
            first.setProcessMemory(2400L);
            MonitorTrendPoint second = new MonitorTrendPoint();
            second.setTime(60_000L);
            second.setProcessCpuUsage(0.0);
            collector.addTrendPoint(first);
            collector.addTrendPoint(second);

            MonitorTrendPoint aggregate = collector.getHistoryTrend().getFirst();
            assertEquals(60.0, aggregate.getCpuUsage());
            assertEquals(2400L, aggregate.getProcessMemory());
            assertEquals(0.0, aggregate.getProcessCpuUsage());
            assertNull(aggregate.getProcessMemoryUsage());
        }

        @Test
        @DisplayName("未跨越聚合边界时 historyBuffer 为空")
        void historyBuffer_notAggregatedBeforeBoundary() {
            MonitorDataCollector collector = new MonitorDataCollector();

            collector.addTrendPoint(point(0L, 1));
            collector.addTrendPoint(point(59999L, 2));

            assertTrue(collector.getHistoryTrend().isEmpty());
        }

        @Test
        @DisplayName("历史缓冲保留 10080 个聚合点并 FIFO 淘汰")
        void addTrendPoint_historyCapacityIs10080AndFifo() {
            MonitorDataCollector collector = new MonitorDataCollector();

            for (int i = 0; i <= 10080; i++) {
                long start = i * 65000L;
                collector.addTrendPoint(point(start, i));
                collector.addTrendPoint(point(start + 60000L, i));
            }

            List<MonitorTrendPoint> history = collector.getHistoryTrend();
            assertEquals(10080, history.size());
            assertEquals(125000L, history.getFirst().getTime());
            assertEquals(655260000L, history.getLast().getTime());
        }

        @Test
        @DisplayName("getHistoryTrend 返回快照而不是内部队列")
        void getHistoryTrend_returnSnapshot() {
            MonitorDataCollector collector = new MonitorDataCollector();
            collector.addTrendPoint(point(0L, 1));
            collector.addTrendPoint(point(60000L, 2));

            collector.getHistoryTrend().clear();

            assertEquals(1, collector.getHistoryTrend().size());
        }

    }

    @Nested
    @DisplayName("OSHI 初始化降级")
    class OshiFallback {

        @ParameterizedTest(name = "{0}")
        @MethodSource("failingSystemInfoFactories")
        @DisplayName("创建 SystemInfo 或初始化采样基线失败时降级为不可用，不采样也不提供 SystemInfo")
        void init_platformFailureFallsBackToUnavailable(Supplier<SystemInfo> systemInfoFactory) {
            MonitorDataCollector collector = new MonitorDataCollector(systemInfoFactory, System::currentTimeMillis, null);

            collector.init();
            collector.collect();

            assertFalse(collector.isMonitorAvailable());
            assertTrue(collector.getRecentTrend().isEmpty());
            assertThrows(IllegalStateException.class, collector::getSystemInfo);
        }

        static Stream<Arguments> failingSystemInfoFactories() {
            return Stream.of(
                    failingFactory("OSHI 不支持当前平台", () -> {
                        throw new UnsupportedOperationException("Operating system not supported");
                    }),
                    failingFactory("JNA 原生库加载失败", () -> {
                        throw new UnsatisfiedLinkError("Unable to load library 'c'");
                    }),
                    failingFactory("JNA 类初始化失败", () -> {
                        throw new NoClassDefFoundError("Could not initialize class com.sun.jna.Native");
                    }),
                    failingFactory("OSHI 静态初始化失败", () -> {
                        throw new ExceptionInInitializerError("OSHI 静态初始化失败");
                    }),
                    failingFactory("初始化采样基线时缺少 native image 登记", () -> new SystemInfo() {
                        @Override
                        public HardwareAbstractionLayer getHardware() {
                            throw new LinkageError("缺少 JNI 登记");
                        }
                    })
            );
        }

        private static Arguments failingFactory(String name, Supplier<SystemInfo> factory) {
            return Arguments.of(Named.of(name, factory));
        }

        @Test
        @DisplayName("创建 SystemInfo 抛出 LinkageError 以外的 Error 时继续向上抛出")
        void init_nonLinkageErrorRethrows() {
            MonitorDataCollector collector = new MonitorDataCollector(() -> {
                throw new OutOfMemoryError("Java heap space");
            }, System::currentTimeMillis, null);

            assertThrows(OutOfMemoryError.class, collector::init);
        }

    }

    @Nested
    @DisplayName("collect 采样")
    class Collect {

        @Test
        @DisplayName("Windows 单项拒绝访问时保留其他指标，恢复后重新采样")
        void windowsPartialFailureKeepsCollecting() {
            NetworkIF net = mock(NetworkIF.class);
            when(net.updateAttributes()).thenReturn(true, false, true, true);
            when(net.getBytesRecv()).thenReturn(100L, 550L, 2050L);
            HardwareAbstractionLayer hardware = mock(HardwareAbstractionLayer.class);
            when(hardware.getNetworkIFs()).thenReturn(List.of(net));
            when(hardware.getProcessor()).thenReturn(processor);
            when(hardware.getMemory()).thenReturn(memory);
            when(memory.getTotal()).thenThrow(new LastErrorException(5)).thenReturn(4000L);
            WindowsMonitorSampler.Counters counters = mock(WindowsMonitorSampler.Counters.class);
            when(counters.systemTimes(processor)).thenReturn(new WindowsMonitorSampler.CpuTimes(0, 100));
            when(counters.processMemory()).thenReturn(1000L);
            when(processor.getLogicalProcessorCount()).thenReturn(1);
            SystemInfo oshi = mock(SystemInfo.class);
            when(oshi.getHardware()).thenReturn(hardware);
            MonitorDataCollector collector = new MonitorDataCollector(() -> oshi, clock::get,
                    new WindowsMonitorSampler(counters, System::nanoTime));
            collector.init();

            collectAt(collector, 5_000);
            MonitorTrendPoint failed = collector.getLatestSample();
            assertEquals(List.of("系统内存"), failed.getAccessDeniedMetrics());
            assertNull(failed.getMemoryUsage());
            assertNull(failed.getNetworkDownloadSpeed());
            assertNull(failed.getProcessMemoryUsage());
            assertEquals(1, collector.getProcessMemorySamples().size());

            collectAt(collector, 10_000);
            assertTrue(collector.getLatestSample().getAccessDeniedMetrics().isEmpty());
            assertNull(collector.getLatestSample().getNetworkDownloadSpeed());
            assertEquals(25.0, collector.getLatestSample().getProcessMemoryUsage());

            collectAt(collector, 15_000);
            assertEquals(300L, collector.getLatestSample().getNetworkDownloadSpeed());
            assertFalse(collector.isSamplingStopped());
        }

        @Test
        @DisplayName("初始化之前 collect 不产生采样点")
        void collect_beforeInitDoesNothing() {
            MonitorDataCollector collector = new MonitorDataCollector();

            collector.collect();

            assertTrue(collector.getRecentTrend().isEmpty());
            assertFalse(collector.isMonitorAvailable());
        }

        @Test
        @DisplayName("初始化后 collect 依次追加合理取值范围内的采样点")
        void collect_appendsPlausiblePoints() {
            MonitorDataCollector collector = new MonitorDataCollector();
            collector.init();
            assumeTrue(collector.isMonitorAvailable(), "当前平台无法初始化 OSHI");
            long before = System.currentTimeMillis();

            collector.collect();
            collector.collect();

            long after = System.currentTimeMillis();
            List<MonitorTrendPoint> recent = collector.getRecentTrend();
            assertEquals(2, recent.size());
            assertTrue(recent.get(0).getTime() <= recent.get(1).getTime());
            for (MonitorTrendPoint point : recent) {
                assertTrue(point.getTime() >= before && point.getTime() <= after);
                assertTrue(point.getMemoryUsage() > 0 && point.getMemoryUsage() <= 100);
                assertTrue(point.getSystemMemory() > 0);
                assertTrue(point.getNetworkUploadSpeed() >= 0);
                assertTrue(point.getNetworkDownloadSpeed() >= 0);
                assertTrue(point.getProcessMemory() > 0);
                assertTrue(point.getProcessMemoryUsage() >= 0);
            }
            // Windows 系统时钟的连续两次读数可能相同，等到 CPU 计数器越过下一刻度。
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            MonitorTrendPoint latest = recent.getLast();
            while ((latest.getCpuUsage() == null || latest.getProcessCpuUsage() == null) && System.nanoTime() < deadline) {
                collector.collect();
                latest = collector.getLatestSample();
                assertNotNull(latest);
            }
            assertNotNull(latest.getCpuUsage());
            assertTrue(latest.getCpuUsage() >= 0 && latest.getCpuUsage() <= 100);
            assertNotNull(latest.getProcessCpuUsage());
            assertTrue(latest.getProcessCpuUsage() >= 0);
            assertTrue(collector.getHistoryTrend().isEmpty());
        }

    }

    @Nested
    @DisplayName("采样失败")
    class SamplingFailure {

        static Stream<Throwable> samplingFailures() {
            return Stream.of(new IllegalStateException("采样失败"), new LinkageError("缺少 JNI 登记"));
        }

        @ParameterizedTest
        @MethodSource("samplingFailures")
        @DisplayName("采样抛出异常或 LinkageError 后停止采样，当前值不可用并保留已有趋势，后续调度不再访问 OSHI")
        void collect_failureStopsSampling(Throwable failure) {
            when(os.getProcess(42)).thenReturn(process);
            MonitorDataCollector collector = mockedCollector();
            collectAt(collector, 0);
            MonitorTrendPoint beforeFailure = collector.getLatestSample();
            doThrow(failure).when(memory).getTotal();

            collectAt(collector, 5_000);
            collectAt(collector, 10_000);
            collectAt(collector, 15_000);

            assertTrue(collector.isSamplingStopped());
            assertFalse(collector.isMonitorAvailable());
            assertNull(collector.getLatestSample());
            assertEquals(List.of(beforeFailure), collector.getRecentTrend());
            verify(memory, times(2)).getTotal();
        }

        @Test
        @DisplayName("最近一次采样超过三个采样间隔后不再作为当前值")
        void getLatestSample_expiresAfterThreeIntervals() {
            when(os.getProcess(42)).thenReturn(process);
            MonitorDataCollector collector = mockedCollector();
            collectAt(collector, 0);
            MonitorTrendPoint sample = collector.getRecentTrend().getFirst();

            clock.set(START_TIME + 15_000);
            assertSame(sample, collector.getLatestSample());

            clock.set(START_TIME + 15_001);
            assertNull(collector.getLatestSample());
        }

    }

    @Nested
    @DisplayName("采样换算")
    class SampleConversion {

        @Test
        @DisplayName("使用率换算为百分比并四舍五入到一位小数")
        void collect_roundsUsageToOneDecimal() {
            when(os.getProcess(42)).thenReturn(process);
            MonitorDataCollector collector = mockedCollector();

            collector.collect();

            MonitorTrendPoint point = collector.getRecentTrend().getFirst();
            assertEquals(12.3, point.getCpuUsage());
            assertEquals(66.7, point.getMemoryUsage());
            assertEquals(2000L, point.getSystemMemory());
            assertEquals(33.3, point.getProcessMemoryUsage());
            assertEquals(1000L, point.getProcessMemory());
            collector.collect();
            assertEquals(2, collector.getProcessMemorySamples().getFirst().sampleCount());
            assertEquals(2000L, collector.getProcessMemorySamples().getFirst().processRssByteSum());
        }

        @Test
        @DisplayName("初始化时取不到进程信息则首次采样的进程 CPU 记为 0，之后按增量计算，计数器回退记为 0")
        void collect_processCpuRateNeedsPreviousSample() {
            when(os.getProcess(42)).thenReturn(null, process, process, process);
            when(process.getKernelTime()).thenReturn(1_000_000_000_000L, 1_000_000_000_000L, 0L);
            when(process.getUserTime()).thenReturn(0L, 1_000_000L, 0L);
            MonitorDataCollector collector = mockedCollector();

            collector.collect();
            collector.collect();
            collector.collect();

            List<MonitorTrendPoint> recent = collector.getRecentTrend();
            assertEquals(0.0, recent.get(0).getProcessCpuUsage());
            assertTrue(recent.get(1).getProcessCpuUsage() > 0);
            assertEquals(0.0, recent.get(2).getProcessCpuUsage());
        }

    }

    /**
     * 仅设置 time / cpuUsage 等线性值的简易点（用于容量与 FIFO 顺序断言）。
     */
    private MonitorTrendPoint point(long time, long seq) {
        MonitorTrendPoint point = new MonitorTrendPoint();
        point.setTime(time);
        point.setCpuUsage((double) seq);
        point.setMemoryUsage(seq + 10.0);
        point.setNetworkUploadSpeed(seq * 100);
        point.setNetworkDownloadSpeed(seq * 200);
        point.setProcessCpuUsage(seq + 1.0);
        point.setProcessMemoryUsage(seq + 2.0);
        point.setProcessMemory(seq * 1000);
        return point;
    }

    /**
     * 全字段显式赋值点（用于聚合算法精确断言）。
     */
    private MonitorTrendPoint fullPoint(long time, double cpu, double mem, long upload, long download,
                                        double procCpu, double procMemUsage, long procMem) {
        MonitorTrendPoint point = new MonitorTrendPoint();
        point.setTime(time);
        point.setCpuUsage(cpu);
        point.setMemoryUsage(mem);
        point.setNetworkUploadSpeed(upload);
        point.setNetworkDownloadSpeed(download);
        point.setProcessCpuUsage(procCpu);
        point.setProcessMemoryUsage(procMemUsage);
        point.setProcessMemory(procMem);
        return point;
    }

}