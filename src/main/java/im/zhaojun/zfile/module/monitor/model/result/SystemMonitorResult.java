package im.zhaojun.zfile.module.monitor.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * 系统监控完整结果
 *
 * @author zhaojun
 */
@Data
@Schema(description = "系统监控信息")
public class SystemMonitorResult {

    @Schema(description = "系统信息；CPU 与内存占用在没有有效采样时为 null，主机名、CPU 型号、总内存和系统运行时间在 OSHI 不可用时为 null")
    private SystemInfoResult system;

    @Schema(description = "进程信息；进程 CPU 与内存占用在没有有效采样时为 null")
    private ProcessInfoResult process;

    @Schema(description = "网络信息；上传与下载速率在没有有效采样时为 null")
    private NetworkInfoResult network;

    @Schema(description = "采样是否因失败而停止；为 true 时本进程不再采样，重启后重新采集")
    private boolean samplingStopped;

    @Schema(description = "当前采样遇到 Windows 访问拒绝时的运行账户提示")
    private String samplingWarning;

    @Schema(description = "高频缓冲趋势数据（默认近 10 分钟，每 5 秒一个采样点；点数恒定，不随保留时长增长）")
    private List<MonitorTrendPoint> trend;

}