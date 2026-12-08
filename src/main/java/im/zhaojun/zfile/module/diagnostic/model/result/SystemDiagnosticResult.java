package im.zhaojun.zfile.module.diagnostic.model.result;

import im.zhaojun.zfile.module.diagnostic.model.enums.DiagnosticStatus;
import im.zhaojun.zfile.module.diagnostic.model.enums.DiagnosticTaskStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 系统一键诊断结果。
 *
 * <p>同一结构同时用于任务执行中的进度快照和最终结果，前端按 {@code taskStatus} 区分。</p>
 *
 * @author zhaojun
 */
@Data
@Schema(description = "系统一键诊断结果")
public class SystemDiagnosticResult {

    @Schema(description = "诊断任务 ID，用于查询进度和停止诊断")
    private String taskId;

    @Schema(description = "诊断任务执行状态")
    private DiagnosticTaskStatus taskStatus;

    @Schema(description = "已结束诊断项的聚合状态")
    private DiagnosticStatus status;

    @Schema(description = "检测开始时间戳")
    private long startedAt;

    @Schema(description = "检测完成时间戳，未结束时为 0")
    private long checkedAt;

    @Schema(description = "检测已耗时")
    private long elapsedMillis;

    @Schema(description = "诊断项总数")
    private int totalCount;

    @Schema(description = "已结束的诊断项数量")
    private int finishedCount;

    @Schema(description = "本次请求实际用于生成回调和代理下载链接的 ZFile 后端地址")
    private String effectiveBackendAddress;

    @Schema(description = "管理员浏览器当前访问来源")
    private String browserOrigin;

    @Schema(description = "正常项数量")
    private int healthyCount;

    @Schema(description = "警告项数量")
    private int warningCount;

    @Schema(description = "异常项数量")
    private int failedCount;

    @Schema(description = "跳过项数量")
    private int skippedCount;

    @Schema(description = "各项诊断结果")
    private List<DiagnosticItemResult> items = new ArrayList<>();

}