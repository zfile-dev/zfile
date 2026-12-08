package im.zhaojun.zfile.module.monitor.scheduler;

import com.sun.jna.LastErrorException;
import com.sun.jna.platform.win32.WinError;
import im.zhaojun.zfile.module.monitor.model.result.MonitorTrendPoint;
import lombok.extern.slf4j.Slf4j;
import oshi.hardware.CentralProcessor;

import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

@Slf4j
final class WindowsMonitorSampler {

    interface Counters {

        CpuTimes systemTimes(CentralProcessor processor);

        long processTime();

        long processMemory();

    }

    record CpuTimes(long idle, long total) {

        CpuTimes plus(CpuTimes other) {
            return new CpuTimes(idle + other.idle, total + other.total);
        }

    }

    private final Counters counters;

    private final LongSupplier nanoTime;

    private final Map<String, String> failures = new HashMap<>();

    private CpuTimes previousSystem;

    private Long previousProcess;

    private long previousNanos;

    WindowsMonitorSampler(Counters counters, LongSupplier nanoTime) {
        this.counters = counters;
        this.nanoTime = nanoTime;
    }

    void sample(CentralProcessor processor, MonitorTrendPoint point) {
        CpuTimes system = read("系统 CPU", () -> counters.systemTimes(processor), point);
        if (system != null && previousSystem != null) {
            long total = system.total - previousSystem.total;
            long idle = system.idle - previousSystem.idle;
            if (total > 0 && idle >= 0 && idle <= total) {
                point.setCpuUsage(percent(total - idle, total));
            }
        }
        previousSystem = system;

        Long process = read("进程 CPU", counters::processTime, point);
        long now = nanoTime.getAsLong();
        long elapsed = now - previousNanos;
        if (process != null && previousProcess != null && process >= previousProcess && elapsed > 0) {
            // GetProcessTimes 以 100ns 为单位，进程占用按整机逻辑处理器数归一化。
            point.setProcessCpuUsage(percent((process - previousProcess) * 100.0,
                    (double) elapsed * processor.getLogicalProcessorCount()));
        }
        previousProcess = process;
        previousNanos = now;
        point.setProcessMemory(read("进程内存", counters::processMemory, point));
    }

    private static double percent(double used, double total) {
        return Math.min(100.0, Math.round(used / total * 1000.0) / 10.0);
    }

    <T> T read(String metric, Supplier<T> query, MonitorTrendPoint point) {
        try {
            T value = query.get();
            failures.remove(metric);
            return value;
        } catch (RuntimeException | LinkageError e) {
            if (e instanceof LastErrorException error && error.getErrorCode() == WinError.ERROR_ACCESS_DENIED) {
                point.getAccessDeniedMetrics().add(metric);
            }
            String reason = e.toString();
            if (!reason.equals(failures.put(metric, reason))) {
                log.warn("读取 Windows {} 失败", metric, e);
            }
            return null;
        }
    }

}