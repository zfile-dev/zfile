package im.zhaojun.zfile.module.monitor.scheduler;

import com.sun.jna.Platform;
import im.zhaojun.zfile.module.monitor.model.result.MonitorTrendPoint;
import im.zhaojun.zfile.module.monitor.model.result.ProcessMemorySample;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import oshi.SystemInfo;
import oshi.hardware.CentralProcessor;
import oshi.hardware.GlobalMemory;
import oshi.hardware.NetworkIF;
import oshi.software.os.OSProcess;
import oshi.software.os.OperatingSystem;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * 采集并在内存保留近期原始数据和聚合历史，重启后清空，查询返回快照副本。
 *
 * @author zhaojun
 */
@Slf4j
@Component
public class MonitorDataCollector {

    private static final long SAMPLE_INTERVAL_MILLIS = 5_000;

    /**
     * 当前值的有效期。调度被阻塞或采样调用挂起时没有新的采样点，也不会抛出异常，
     * 超过三个采样间隔的最近一次采样不再作为当前值。
     */
    private static final long LATEST_SAMPLE_MAX_AGE_MILLIS = 3 * SAMPLE_INTERVAL_MILLIS;

    private static final Duration RECENT_WINDOW = Duration.ofMinutes(10);

    private static final Duration AGGREGATE_INTERVAL = Duration.ofMinutes(1);

    private static final Duration RETENTION = Duration.ofDays(7);

    private static final int RECENT_BUFFER_CAPACITY = Math.toIntExact(RECENT_WINDOW.toMillis() / SAMPLE_INTERVAL_MILLIS);

    private static final int HISTORY_BUFFER_CAPACITY = Math.toIntExact(RETENTION.dividedBy(AGGREGATE_INTERVAL));

    /**
     * 高频采样缓冲，供 {@code /info} 和 SSE 推送读取近期趋势。
     */
    private final Deque<MonitorTrendPoint> recentBuffer = new ConcurrentLinkedDeque<>();

    /**
     * 聚合历史缓冲，供 {@code /trend} 查询。
     */
    private final Deque<MonitorTrendPoint> historyBuffer = new ConcurrentLinkedDeque<>();

    private final ProcessMemorySamples processMemorySamples = new ProcessMemorySamples();

    public List<ProcessMemorySample> getProcessMemorySamples() {
        return processMemorySamples.snapshot();
    }

    /**
     * 当前聚合窗口内累积的采样点，达到聚合间隔时平均聚合并清空。仅由单线程的 {@link #collect()} 访问，无需额外同步。
     */
    private final List<MonitorTrendPoint> aggregateWindow = new ArrayList<>();

    /**
     * 当前聚合窗口的起始时间戳（毫秒）。0 表示尚未开始任何窗口。
     */
    private long aggregateWindowStart = 0;

    /**
     * OSHI/JNA 依赖平台原生能力，native image 下初始化失败时监控降级为空数据，不影响主应用启动。
     * 初始化成功后为 true，采集器整体停止后置为 false。Windows 单项指标读取失败时继续采集其他指标。
     * 初始化（含创建 SystemInfo）抛出异常或 {@link LinkageError}（原生库加载失败、类初始化失败、
     * native image 缺少反射或 JNI 登记）时保持 false，本进程不再采样；其他 {@link Error} 继续抛出。
     */
    private volatile boolean monitorAvailable = false;

    /**
     * 采样抛出异常或 {@link LinkageError} 时置为 true，本进程之后的调度不再访问 OSHI，重启后才重新采集。
     */
    private volatile boolean samplingStopped = false;

    /**
     * 最近一次成功采样的数据点，作为系统、进程和网络的当前值；采样失败时清空。
     */
    private volatile MonitorTrendPoint latestSample;

    private final Supplier<SystemInfo> systemInfoFactory;

    private final LongSupplier clock;

    private final WindowsMonitorSampler windowsSampler;

    /**
     * init 完成采样基线后才赋值，失败时保持 null，采样和系统信息查询共用该实例。
     */
    private volatile SystemInfo systemInfo;

    /**
     * 上一次的 CPU ticks，用于计算 CPU 使用率
     */
    private long[] prevCpuTicks;

    /**
     * 上一次的网络上传总字节数
     */
    private long lastUploadBytes = 0;

    /**
     * 上一次的网络下载总字节数
     */
    private long lastDownloadBytes = 0;

    /**
     * 上一次采样时间
     */
    private long lastSampleTime = 0;

    /**
     * 当前进程 PID
     */
    private int currentPid;

    /**
     * 上一次进程采样时间（纳秒）
     */
    private long lastProcessTime = 0;

    /**
     * 上一次进程 CPU 时间（纳秒）
     */
    private long lastProcessCpuTime = 0;

    public MonitorDataCollector() {
        this(SystemInfo::new, System::currentTimeMillis, Platform.isWindows()
                ? new WindowsMonitorSampler(new WindowsPerformanceCounters(), System::nanoTime) : null);
    }

    /**
     * @param   systemInfoFactory
     *          在 {@link #init()} 中调用一次，创建采集使用的 OSHI 系统信息对象
     * @param   clock
     *          采样时间戳（毫秒）来源
     * @param   windowsSampler
     *          Windows 原生采集器，其他系统使用 OSHI
     */
    MonitorDataCollector(Supplier<SystemInfo> systemInfoFactory, LongSupplier clock, WindowsMonitorSampler windowsSampler) {
        this.windowsSampler = windowsSampler;
        this.systemInfoFactory = systemInfoFactory;
        this.clock = clock;
    }

    /**
     * 创建 OSHI 系统信息对象并获取初始的 CPU ticks 和网络流量。
     */
    @PostConstruct
    public void init() {
        try {
            SystemInfo created = systemInfoFactory.get();
            initializeOshiState(created);
            systemInfo = created;
            monitorAvailable = true;
        } catch (Exception | LinkageError e) {
            monitorAvailable = false;
            log.warn("系统监控数据采集器初始化失败，监控数据将降级为空数据", e);
            return;
        }

        log.info("系统监控数据采集器初始化完成，当前进程 PID: {}，采样间隔={}，recentBuffer 容量={}，"
                        + "聚合粒度={}，保留时长={}，historyBuffer 容量={}",
                currentPid, Duration.ofMillis(SAMPLE_INTERVAL_MILLIS), RECENT_BUFFER_CAPACITY,
                AGGREGATE_INTERVAL, RETENTION, HISTORY_BUFFER_CAPACITY);
    }

    private void initializeOshiState(SystemInfo oshi) {
        CentralProcessor processor = oshi.getHardware().getProcessor();
        if (windowsSampler == null) {
            prevCpuTicks = processor.getSystemCpuLoadTicks();
        } else {
            windowsSampler.sample(processor, new MonitorTrendPoint());
        }

        sampleNetwork(oshi, new MonitorTrendPoint(), clock.getAsLong());
        if (windowsSampler != null) {
            currentPid = Math.toIntExact(ProcessHandle.current().pid());
            return;
        }

        OperatingSystem os = oshi.getOperatingSystem();
        currentPid = os.getProcessId();
        OSProcess process = os.getProcess(currentPid);
        if (process != null) {
            lastProcessCpuTime = process.getKernelTime() + process.getUserTime();
            lastProcessTime = System.nanoTime();
        }
    }

    /**
     * 采集系统监控数据，更新当前值、近期采样与聚合历史。
     * Windows 单项指标读取失败时保留该采样点的其他读数。整次采样失败时清空当前值、停止采样并保留历史。
     */
    @Scheduled(fixedRate = SAMPLE_INTERVAL_MILLIS)
    public void collect() {
        SystemInfo oshi = systemInfo;
        if (oshi == null || samplingStopped) {
            return;
        }

        try {
            MonitorTrendPoint point = sample(oshi);
            addTrendPoint(point);
            latestSample = point;
        } catch (Exception | LinkageError e) {
            monitorAvailable = false;
            latestSample = null;
            samplingStopped = true;
            log.warn("系统监控数据采集失败，本进程已停止采集，重启后重新采集", e);
        }
    }

    /**
     * 采样是否因失败而停止，停止后本进程不再采样。
     *
     * @return  true 表示采样失败后已停止
     */
    public boolean isSamplingStopped() {
        return samplingStopped;
    }

    private MonitorTrendPoint sample(SystemInfo oshi) {
        MonitorTrendPoint point = new MonitorTrendPoint();
        long currentTime = clock.getAsLong();
        point.setTime(currentTime);

        CentralProcessor processor = oshi.getHardware().getProcessor();
        if (windowsSampler != null) {
            windowsSampler.sample(processor, point);
        } else {
            double cpuUsage = processor.getSystemCpuLoadBetweenTicks(prevCpuTicks) * 100;
            prevCpuTicks = processor.getSystemCpuLoadTicks();
            point.setCpuUsage(round1(cpuUsage));
        }

        Long totalMemory = windowsSampler == null ? sampleMemory(oshi, point)
                : windowsSampler.read("系统内存", () -> sampleMemory(oshi, point), point);
        sampleNetwork(oshi, point, currentTime);

        if (windowsSampler == null) {
            sampleProcess(oshi.getOperatingSystem(), processor, point);
        }
        Long processMemory = point.getProcessMemory();
        if (processMemory != null) {
            processMemorySamples.add(currentTime, processMemory);
            if (totalMemory != null) {
                point.setProcessMemoryUsage(round1((double) processMemory / totalMemory * 100));
            }
        }

        if (log.isTraceEnabled()) {
            log.trace("系统监控数据采集完成: CPU={}%, 内存={}%, 上传={}/s, 下载={}/s",
                    point.getCpuUsage(), point.getMemoryUsage(),
                    point.getNetworkUploadSpeed(), point.getNetworkDownloadSpeed());
        }
        return point;
    }

    private Long sampleMemory(SystemInfo oshi, MonitorTrendPoint point) {
        GlobalMemory memory = oshi.getHardware().getMemory();
        long total = memory.getTotal();
        long available = memory.getAvailable();
        if (total <= 0 || available < 0 || available > total) {
            throw new IllegalStateException("系统内存读数无效，total=" + total + ", available=" + available);
        }
        long used = total - available;
        point.setMemoryUsage(round1((double) used / total * 100));
        point.setSystemMemory(used);
        return total;
    }

    private void sampleNetwork(SystemInfo oshi, MonitorTrendPoint point, long time) {
        long[] bytes = windowsSampler == null ? getTotalNetworkBytes(oshi)
                : windowsSampler.read("网络流量", () -> getTotalNetworkBytes(oshi), point);
        if (bytes == null) {
            lastSampleTime = 0;
            return;
        }
        if (lastSampleTime != 0) {
            long elapsedSeconds = (time - lastSampleTime) / 1000;
            point.setNetworkUploadSpeed((long) rate(bytes[0] - lastUploadBytes, lastSampleTime, elapsedSeconds));
            point.setNetworkDownloadSpeed((long) rate(bytes[1] - lastDownloadBytes, lastSampleTime, elapsedSeconds));
        }
        lastUploadBytes = bytes[0];
        lastDownloadBytes = bytes[1];
        lastSampleTime = time;
    }

    private void sampleProcess(OperatingSystem os, CentralProcessor processor, MonitorTrendPoint point) {
        OSProcess process = os.getProcess(currentPid);
        if (process != null) {
            point.setProcessMemory(process.getResidentSetSize());
            // 进程 CPU 使用率（基于两次采样计算）
            long currentProcessCpuTime = process.getKernelTime() + process.getUserTime();
            long currentProcessTime = System.nanoTime();

            // CPU 时间差（毫秒转纳秒）
            long cpuTimeDiff = (currentProcessCpuTime - lastProcessCpuTime) * 1_000_000L;
            long realTimeDiff = currentProcessTime - lastProcessTime;
            int cpuCount = processor.getLogicalProcessorCount();
            point.setProcessCpuUsage(round1(rate(cpuTimeDiff, lastProcessTime, realTimeDiff) / cpuCount * 100));

            lastProcessCpuTime = currentProcessCpuTime;
            lastProcessTime = currentProcessTime;
        } else {
            lastProcessTime = 0;
        }
    }

    /**
     * 两次采样之间的增量速率。没有上次采样（lastTime 为 0）或间隔为 0 时无法计算，
     * 计数器重置产生的负增量也按 0 处理，因此首次采样和重置后的速率都记为 0。
     */
    private static double rate(long delta, long lastTime, long elapsed) {
        if (lastTime <= 0 || elapsed <= 0) {
            return 0;
        }
        return Math.max(0, (double) delta / elapsed);
    }

    /**
     * 判断当前进程内 OSHI 监控采集是否可用。
     *
     * @return  true 表示初始化成功且最近一次采样未失败；false 表示初始化失败或最近一次采样失败
     */
    public boolean isMonitorAvailable() {
        return monitorAvailable;
    }

    /**
     * 获取采集器初始化成功时创建的 OSHI 系统信息对象，供系统信息查询复用。
     *
     * @return  SystemInfo 实例
     * @throws  IllegalStateException
     *          采集器尚未初始化或初始化失败
     */
    public SystemInfo getSystemInfo() {
        SystemInfo current = systemInfo;
        if (current == null) {
            throw new IllegalStateException("系统监控数据采集器未初始化成功，OSHI 系统信息不可用");
        }
        return current;
    }

    /**
     * 将采样点写入 recentBuffer（FIFO 淘汰），并按聚合窗口边界把窗口内采样点聚合进 historyBuffer。
     *
     * @param   point
     *          本次采样点
     */
    void addTrendPoint(MonitorTrendPoint point) {
        recentBuffer.addLast(point);
        while (recentBuffer.size() > RECENT_BUFFER_CAPACITY) {
            recentBuffer.removeFirst();
        }

        accumulateForAggregation(point);
    }

    /**
     * 累积采样点，达到聚合间隔后写入一个历史点并重置窗口。
     *
     * @param   point
     *          本次采样点
     */
    private void accumulateForAggregation(MonitorTrendPoint point) {
        if (point.getTime() == null) {
            return;
        }
        if (aggregateWindow.isEmpty()) {
            aggregateWindowStart = point.getTime();
        }
        aggregateWindow.add(point);

        if (point.getTime() - aggregateWindowStart >= AGGREGATE_INTERVAL.toMillis()) {
            MonitorTrendPoint aggregated = aggregate(aggregateWindow);
            historyBuffer.addLast(aggregated);
            while (historyBuffer.size() > HISTORY_BUFFER_CAPACITY) {
                historyBuffer.removeFirst();
            }
            aggregateWindow.clear();
            aggregateWindowStart = 0;
        }
    }

    /**
     * 各采样指标取算术平均，时间戳取窗口内最后一个采样点的实际时间。
     *
     * @param   window
     *          聚合窗口内的采样点（非空）
     * @return  聚合后的历史点
     */
    private MonitorTrendPoint aggregate(List<MonitorTrendPoint> window) {
        MonitorTrendPoint aggregated = new MonitorTrendPoint();
        aggregated.setTime(window.getLast().getTime());
        aggregated.setCpuUsage(averagePercent(window, MonitorTrendPoint::getCpuUsage));
        aggregated.setMemoryUsage(averagePercent(window, MonitorTrendPoint::getMemoryUsage));
        aggregated.setSystemMemory(averageBytes(window, MonitorTrendPoint::getSystemMemory));
        aggregated.setProcessCpuUsage(averagePercent(window, MonitorTrendPoint::getProcessCpuUsage));
        aggregated.setProcessMemoryUsage(averagePercent(window, MonitorTrendPoint::getProcessMemoryUsage));
        aggregated.setProcessMemory(averageBytes(window, MonitorTrendPoint::getProcessMemory));
        aggregated.setNetworkUploadSpeed(averageBytes(window, MonitorTrendPoint::getNetworkUploadSpeed));
        aggregated.setNetworkDownloadSpeed(averageBytes(window, MonitorTrendPoint::getNetworkDownloadSpeed));
        return aggregated;
    }

    private Double averagePercent(List<MonitorTrendPoint> window, Function<MonitorTrendPoint, Double> metric) {
        OptionalDouble mean = window.stream().map(metric).filter(Objects::nonNull).mapToDouble(Double::doubleValue).average();
        return mean.isPresent() ? round1(mean.getAsDouble()) : null;
    }

    private Long averageBytes(List<MonitorTrendPoint> window, Function<MonitorTrendPoint, Long> metric) {
        OptionalDouble mean = window.stream().map(metric).filter(Objects::nonNull).mapToDouble(Long::doubleValue).average();
        return mean.isPresent() ? Math.round(mean.getAsDouble()) : null;
    }

    private double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    /**
     * 获取所有网卡的总流量
     *
     * @param   oshi
     *          OSHI 系统信息对象
     * @return  [上传总字节数, 下载总字节数]
     */
    private long[] getTotalNetworkBytes(SystemInfo oshi) {
        long totalUpload = 0;
        long totalDownload = 0;

        List<NetworkIF> networkIFs = oshi.getHardware().getNetworkIFs();
        for (NetworkIF net : networkIFs) {
            if (!net.updateAttributes() && windowsSampler != null) {
                throw new IllegalStateException("读取网卡流量失败: " + net.getName());
            }
            totalUpload += net.getBytesSent();
            totalDownload += net.getBytesRecv();
        }

        return new long[]{totalUpload, totalDownload};
    }

    /**
     * 返回近期原始采样点的快照；容量由近期窗口和采样间隔决定，不随历史保留期增长。
     *
     * @return  recentBuffer 快照副本
     */
    public List<MonitorTrendPoint> getRecentTrend() {
        return new ArrayList<>(recentBuffer);
    }

    /**
     * 获取按分钟聚合的历史趋势数据快照。
     *
     * @return  historyBuffer 快照副本
     */
    public List<MonitorTrendPoint> getHistoryTrend() {
        return new ArrayList<>(historyBuffer);
    }

    /**
     * 获取最近一次成功采样的数据点，调用方按需读取其中的系统、进程和网络指标。
     *
     * @return  最近一次采样点；尚未产生采样点、最近一次采样失败、采样点超过有效期或采集不可用时为 null
     */
    public MonitorTrendPoint getLatestSample() {
        MonitorTrendPoint sample = latestSample;
        if (sample == null || clock.getAsLong() - sample.getTime() > LATEST_SAMPLE_MAX_AGE_MILLIS) {
            return null;
        }
        return sample;
    }

}