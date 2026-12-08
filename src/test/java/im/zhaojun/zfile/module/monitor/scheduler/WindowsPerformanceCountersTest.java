package im.zhaojun.zfile.module.monitor.scheduler;

import org.junit.jupiter.api.Test;
import oshi.hardware.CentralProcessor.LogicalProcessor;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WindowsPerformanceCountersTest {

    @Test
    void readsEachActiveGroupOnceAndSumsTimesBeforeCalculatingLoad() {
        List<LogicalProcessor> cpus = List.of(new LogicalProcessor(1, 0, 0, 0, 0),
                new LogicalProcessor(63, 0, 0, 0, 0), new LogicalProcessor(1, 0, 0, 0, 1));
        List<Long> masks = new ArrayList<>();
        var sum = WindowsPerformanceCounters.sumGroupTimes(cpus, (group, mask) -> {
            masks.add(mask);
            return group == 0 ? new WindowsMonitorSampler.CpuTimes(80, 100) : new WindowsMonitorSampler.CpuTimes(5, 20);
        });
        assertEquals(List.of(Long.MIN_VALUE + 2, 2L), masks);
        assertEquals(new WindowsMonitorSampler.CpuTimes(85, 120), sum);
    }

}