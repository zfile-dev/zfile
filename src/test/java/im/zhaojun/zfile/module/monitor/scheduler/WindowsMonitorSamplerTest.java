package im.zhaojun.zfile.module.monitor.scheduler;

import com.sun.jna.LastErrorException;
import im.zhaojun.zfile.module.monitor.model.result.MonitorTrendPoint;
import org.junit.jupiter.api.Test;
import oshi.hardware.CentralProcessor;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WindowsMonitorSamplerTest {

    @Test
    void samplesIndependentMetricsAndReestablishesBaselinesAfterReadFailure() {
        WindowsMonitorSampler.Counters counters = mock(WindowsMonitorSampler.Counters.class);
        CentralProcessor processor = mock(CentralProcessor.class);
        when(processor.getLogicalProcessorCount()).thenReturn(4);
        AtomicLong time = new AtomicLong();
        WindowsMonitorSampler sampler = new WindowsMonitorSampler(counters, () -> time.addAndGet(1_000_000_000));
        when(counters.systemTimes(processor))
                .thenReturn(new WindowsMonitorSampler.CpuTimes(100, 200), new WindowsMonitorSampler.CpuTimes(120, 280))
                .thenThrow(new LastErrorException(5))
                .thenReturn(new WindowsMonitorSampler.CpuTimes(200, 400), new WindowsMonitorSampler.CpuTimes(280, 480));
        when(counters.processTime()).thenReturn(0L, 10_000_000L, 10_000_000L)
                .thenThrow(new LastErrorException(87)).thenReturn(15_000_000L);
        when(counters.processMemory()).thenReturn(1024L, 2048L, 4096L)
                .thenThrow(new UnsatisfiedLinkError("K32GetProcessMemoryInfo")).thenReturn(8192L);

        sampler.sample(processor, new MonitorTrendPoint());
        MonitorTrendPoint busy = new MonitorTrendPoint();
        sampler.sample(processor, busy);
        assertEquals(75.0, busy.getCpuUsage());
        assertEquals(25.0, busy.getProcessCpuUsage());

        MonitorTrendPoint denied = new MonitorTrendPoint();
        sampler.sample(processor, denied);
        assertEquals(List.of("系统 CPU"), denied.getAccessDeniedMetrics());
        assertNull(denied.getCpuUsage());
        assertEquals(0.0, denied.getProcessCpuUsage());
        assertNotNull(denied.getProcessMemory());

        MonitorTrendPoint warmup = new MonitorTrendPoint();
        sampler.sample(processor, warmup);
        assertTrue(warmup.getAccessDeniedMetrics().isEmpty());
        assertNull(warmup.getCpuUsage());
        assertNull(warmup.getProcessCpuUsage());
        assertNull(warmup.getProcessMemory());

        MonitorTrendPoint idle = new MonitorTrendPoint();
        sampler.sample(processor, idle);
        assertEquals(0.0, idle.getCpuUsage());
        assertNull(idle.getProcessCpuUsage());
        assertNotNull(idle.getProcessMemory());
    }

}