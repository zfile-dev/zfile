package im.zhaojun.zfile.module.monitor.model.result;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "监控趋势采样点")
public class MonitorTrendPoint {

    @JsonIgnore
    private final List<String> accessDeniedMetrics = new ArrayList<>();

    @Schema(description = "时间戳（毫秒）", example = "1703232000000")
    private Long time;

    @Schema(description = "CPU 使用率（0-100）", example = "22.3")
    private Double cpuUsage;

    @Schema(description = "内存使用率（0-100）", example = "49.8")
    private Double memoryUsage;

    @Schema(description = "系统已用内存（字节）", example = "8589934592")
    private Long systemMemory;

    @Schema(description = "上传速率（字节/秒）", example = "1024000")
    private Long networkUploadSpeed;

    @Schema(description = "下载速率（字节/秒）", example = "5120000")
    private Long networkDownloadSpeed;

    @Schema(description = "ZFile 进程 CPU 使用率（0-100）", example = "3.2")
    private Double processCpuUsage;

    @Schema(description = "ZFile 进程内存使用率（0-100）", example = "2.5")
    private Double processMemoryUsage;

    @Schema(description = "ZFile 进程内存占用（字节）", example = "268435456")
    private Long processMemory;

}