package im.zhaojun.zfile.module.monitor.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 进程信息结果
 *
 * @author zhaojun
 */
@Data
@Schema(description = "进程信息")
public class ProcessInfoResult {

    @Schema(description = "进程 PID", example = "12345")
    private Long pid;

    @Schema(description = "程序运行时间（秒）", example = "86400")
    private Long appUptime;

    @Schema(description = "进程 CPU 使用率（0-100）", example = "5.2")
    private Double processCpuUsage;

    @Schema(description = "进程内存占用（字节）", example = "268435456")
    private Long processMemory;

}