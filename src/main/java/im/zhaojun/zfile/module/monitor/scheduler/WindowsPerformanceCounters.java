package im.zhaojun.zfile.module.monitor.scheduler;

import com.sun.jna.Function;
import com.sun.jna.LastErrorException;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinBase.FILETIME;
import oshi.hardware.CentralProcessor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.function.BiFunction;

final class WindowsPerformanceCounters implements WindowsMonitorSampler.Counters {

    @Override
    public WindowsMonitorSampler.CpuTimes systemTimes(CentralProcessor processor) {
        if (processor.getLogicalProcessorCount() <= 64) {
            return groupTimes();
        }
        // SetThreadGroupAffinity 会收窄 Windows 11 的跨组线程亲和性。只绑定一次性平台线程，保留调度线程的原始亲和性。
        FutureTask<WindowsMonitorSampler.CpuTimes> task = new FutureTask<>(() -> allGroupTimes(processor));
        Thread.ofPlatform().name("zfile-windows-cpu").start(task);
        try {
            return task.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("等待处理器组采样被中断", e);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof Error error) {
                throw error;
            }
            throw (RuntimeException) e.getCause();
        }
    }

    private WindowsMonitorSampler.CpuTimes allGroupTimes(CentralProcessor processor) {
        Function setAffinity = kernelFunction("SetThreadGroupAffinity");
        // GROUP_AFFINITY 为 KAFFINITY mask、WORD group 和三个保留 WORD。
        try (Memory affinity = new Memory(Native.POINTER_SIZE + 8)) {
            affinity.clear();
            return sumGroupTimes(processor.getLogicalProcessors(), (group, mask) -> {
                if (Native.POINTER_SIZE == Long.BYTES) {
                    affinity.setLong(0, mask);
                } else {
                    affinity.setInt(0, mask.intValue());
                }
                affinity.setShort(Native.POINTER_SIZE, group.shortValue());
                check(setAffinity.invokeInt(new Object[]{Kernel32.INSTANCE.GetCurrentThread(), affinity, null}) != 0);
                return groupTimes();
            });
        }
    }

    static WindowsMonitorSampler.CpuTimes sumGroupTimes(List<CentralProcessor.LogicalProcessor> processors,
                                                        BiFunction<Integer, Long, WindowsMonitorSampler.CpuTimes> query) {
        Map<Integer, Long> masks = new LinkedHashMap<>();
        for (CentralProcessor.LogicalProcessor cpu : processors) {
            masks.merge(cpu.getProcessorGroup(), 1L << cpu.getProcessorNumber(), (a, b) -> a | b);
        }
        WindowsMonitorSampler.CpuTimes sum = new WindowsMonitorSampler.CpuTimes(0, 0);
        for (var entry : masks.entrySet()) {
            sum = sum.plus(query.apply(entry.getKey(), entry.getValue()));
        }
        return sum;
    }

    private WindowsMonitorSampler.CpuTimes groupTimes() {
        FILETIME idle = new FILETIME();
        FILETIME kernel = new FILETIME();
        FILETIME user = new FILETIME();
        check(Kernel32.INSTANCE.GetSystemTimes(idle, kernel, user));
        return new WindowsMonitorSampler.CpuTimes(ticks(idle), ticks(kernel) + ticks(user));
    }

    @Override
    public long processTime() {
        FILETIME kernel = new FILETIME();
        FILETIME user = new FILETIME();
        check(Kernel32.INSTANCE.GetProcessTimes(Kernel32.INSTANCE.GetCurrentProcess(),
                new FILETIME(), new FILETIME(), kernel, user));
        return ticks(kernel) + ticks(user);
    }

    @Override
    public long processMemory() {
        // PROCESS_MEMORY_COUNTERS_EX 包含两个 DWORD 和九个 SIZE_T；末项 PrivateUsage 与原 OSHI 的 Private Bytes 口径一致。
        int size = 2 * Integer.BYTES + 9 * Native.SIZE_T_SIZE;
        try (Memory counters = new Memory(size)) {
            counters.setInt(0, size);
            check(kernelFunction("K32GetProcessMemoryInfo").invokeInt(new Object[]{
                    Kernel32.INSTANCE.GetCurrentProcess(), counters, size}) != 0);
            int offset = size - Native.SIZE_T_SIZE;
            return Native.SIZE_T_SIZE == Long.BYTES ? counters.getLong(offset) : Integer.toUnsignedLong(counters.getInt(offset));
        }
    }

    private static Function kernelFunction(String name) {
        return Function.getFunction("kernel32", name, Function.ALT_CONVENTION);
    }

    private static long ticks(FILETIME time) {
        return ((long) time.dwHighDateTime << 32) | Integer.toUnsignedLong(time.dwLowDateTime);
    }

    private static void check(boolean success) {
        if (!success) {
            throw new LastErrorException(Native.getLastError());
        }
    }

}