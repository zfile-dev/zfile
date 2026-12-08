package im.zhaojun.zfile.module.diagnostic.model.enums;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 系统诊断任务的整体执行状态。
 *
 * @author zhaojun
 */
@Schema(description = "系统诊断任务执行状态")
public enum DiagnosticTaskStatus {

    /** 探针仍在执行。 */
    RUNNING,

    /** 全部探针已结束。 */
    COMPLETED,

    /** 管理员主动停止或客户端断开后自动停止。 */
    CANCELLED

}