package im.zhaojun.zfile.module.monitor.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 系统信息结果
 *
 * @author zhaojun
 */
@Data
@Schema(description = "系统信息")
public class SystemInfoResult {

    @Schema(description = "操作系统名称", example = "Linux 5.15.0-generic")
    private String osName;

    @Schema(description = "系统架构", example = "amd64")
    private String osArch;

    @Schema(description = "主机名", example = "zfile-server")
    private String hostName;

    @Schema(description = "CPU 型号", example = "Intel(R) Core(TM) i7-10700 CPU @ 2.90GHz")
    private String cpuModel;

    @Schema(description = "CPU 核心数", example = "8")
    private Integer cpuCores;

    @Schema(description = "CPU 使用率（0-100）", example = "23.5")
    private Double cpuUsage;

    @Schema(description = "系统总内存（字节）", example = "17179869184")
    private Long totalMemory;

    @Schema(description = "已用内存（字节）", example = "8589934592")
    private Long usedMemory;

    @Schema(description = "内存使用率（0-100）", example = "50.0")
    private Double memoryUsage;

    @Schema(description = "系统运行时间（秒）", example = "864000")
    private Long systemUptime;

}