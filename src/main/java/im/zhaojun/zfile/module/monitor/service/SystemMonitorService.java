package im.zhaojun.zfile.module.monitor.service;

import im.zhaojun.zfile.module.monitor.model.enums.MonitorTrendRange;
import im.zhaojun.zfile.module.monitor.model.result.*;
import im.zhaojun.zfile.module.monitor.scheduler.MonitorDataCollector;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import oshi.SystemInfo;
import oshi.hardware.CentralProcessor;
import oshi.software.os.OperatingSystem;

import java.util.List;

/**
 * 系统监控服务
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class SystemMonitorService {

    private final MonitorDataCollector monitorDataCollector;

    /**
     * 程序启动时间（毫秒）
     */
    private final long appStartTime = System.currentTimeMillis();

    public SystemMonitorService(MonitorDataCollector monitorDataCollector) {
        this.monitorDataCollector = monitorDataCollector;
    }

    /**
     * 获取完整的系统监控信息。OSHI/JNA 不可用时系统和进程信息改用不依赖 OSHI 的基础数据，避免触发同一平台原生异常，
     * 拿不到的字段为 null。CPU、内存、网络和进程占用取采集器最近一次有效采样，没有有效采样时为 null。
     *
     * @return  系统监控信息
     */
    public SystemMonitorResult getMonitorInfo() {
        boolean oshiAvailable = monitorDataCollector.isMonitorAvailable();
        MonitorTrendPoint latest = monitorDataCollector.getLatestSample();

        SystemMonitorResult result = new SystemMonitorResult();

        SystemInfoResult system = oshiAvailable ? getSystemInfo() : getFallbackSystemInfo();
        ProcessInfoResult process = oshiAvailable ? getProcessInfo() : getFallbackProcessInfo();
        NetworkInfoResult network = new NetworkInfoResult();
        if (latest != null) {
            List<String> deniedMetrics = latest.getAccessDeniedMetrics();
            if (!deniedMetrics.isEmpty()) {
                result.setSamplingWarning("Windows 拒绝读取" + String.join("、", deniedMetrics) + "。请在 ZFile 运行日志中查看错误详情。");
            }
            system.setCpuUsage(latest.getCpuUsage());
            system.setUsedMemory(latest.getSystemMemory());
            system.setMemoryUsage(latest.getMemoryUsage());
            process.setProcessCpuUsage(latest.getProcessCpuUsage());
            process.setProcessMemory(latest.getProcessMemory());
            network.setUploadSpeed(latest.getNetworkUploadSpeed());
            network.setDownloadSpeed(latest.getNetworkDownloadSpeed());
        }
        result.setSystem(system);
        result.setProcess(process);
        result.setNetwork(network);
        result.setSamplingStopped(monitorDataCollector.isSamplingStopped());
        // /info 仅返回高频缓冲（recentBuffer），点数恒定，不随 retention 增长，避免轮询 payload 膨胀
        result.setTrend(monitorDataCollector.getRecentTrend());

        return result;
    }

    /**
     * 获取不依赖 OSHI 的基础系统信息。
     *
     * @return  基础系统信息
     */
    private SystemInfoResult getFallbackSystemInfo() {
        SystemInfoResult result = new SystemInfoResult();
        result.setOsName(System.getProperty("os.name") + " " + System.getProperty("os.version"));
        result.setOsArch(System.getProperty("os.arch"));
        result.setCpuCores(Runtime.getRuntime().availableProcessors());
        return result;
    }

    /**
     * 获取不依赖 OSHI 的基础进程信息。
     *
     * @return  基础进程信息
     */
    private ProcessInfoResult getFallbackProcessInfo() {
        ProcessInfoResult result = new ProcessInfoResult();
        result.setPid(ProcessHandle.current().pid());
        long appUptime = (System.currentTimeMillis() - appStartTime) / 1000;
        result.setAppUptime(appUptime);
        return result;
    }

    /**
     * 按指定范围查询近期采样或聚合历史。
     *
     * @param   range
     *          时间范围枚举（已由 Controller 完成参数合法性校验）
     * @return  对应范围的趋势数据（与 /info.trend 同结构）
     */
    public List<MonitorTrendPoint> getTrend(MonitorTrendRange range) {
        if (range.isRecent()) {
            return monitorDataCollector.getRecentTrend();
        }

        List<MonitorTrendPoint> history = monitorDataCollector.getHistoryTrend();
        if (range.getWindow() == null || history.isEmpty()) {
            return history;
        }

        // 以历史中最后一个点的时间为参照裁剪近端子区间，避免依赖服务器时钟与采样时钟不一致
        Long latestTime = history.get(history.size() - 1).getTime();
        if (latestTime == null) {
            return history;
        }
        long lowerBound = latestTime - range.getWindow().toMillis();
        return history.stream()
                .filter(point -> point.getTime() != null && point.getTime() >= lowerBound)
                .toList();
    }

    /**
     * 获取 [start, end] 内的聚合趋势，只返回内存历史缓冲中仍保留的数据。
     * 缓冲受保留窗口限制，进程重启后清空。
     *
     * @param   start
     *          区间起始毫秒时间戳，{@code null} 表示不限下界
     * @param   end
     *          区间结束毫秒时间戳，{@code null} 表示不限上界
     * @return  区间内的聚合历史趋势点，全部落在缓冲之外时为空列表
     */
    public List<MonitorTrendPoint> getTrend(Long start, Long end) {
        return monitorDataCollector.getHistoryTrend().stream()
                .filter(point -> point.getTime() != null
                        && (start == null || point.getTime() >= start)
                        && (end == null || point.getTime() <= end))
                .toList();
    }

    private SystemInfoResult getSystemInfo() {
        SystemInfoResult result = new SystemInfoResult();

        SystemInfo oshi = monitorDataCollector.getSystemInfo();
        OperatingSystem os = oshi.getOperatingSystem();
        CentralProcessor processor = oshi.getHardware().getProcessor();

        result.setOsName(os.getFamily() + " " + os.getVersionInfo().getVersion());
        result.setOsArch(System.getProperty("os.arch"));
        result.setHostName(os.getNetworkParams().getHostName());

        CentralProcessor.ProcessorIdentifier cpuId = processor.getProcessorIdentifier();
        result.setCpuModel(cpuId.getName());
        result.setCpuCores(processor.getLogicalProcessorCount());
        try {
            long total = oshi.getHardware().getMemory().getTotal();
            if (total > 0) {
                result.setTotalMemory(total);
            }
        } catch (RuntimeException | LinkageError e) {
            log.debug("读取系统总内存失败", e);
        }
        result.setSystemUptime(os.getSystemUptime());

        return result;
    }

    private ProcessInfoResult getProcessInfo() {
        ProcessInfoResult result = new ProcessInfoResult();

        OperatingSystem os = monitorDataCollector.getSystemInfo().getOperatingSystem();
        int pid = os.getProcessId();
        result.setPid((long) pid);

        long appUptime = (System.currentTimeMillis() - appStartTime) / 1000;
        result.setAppUptime(appUptime);

        return result;
    }

}