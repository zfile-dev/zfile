package im.zhaojun.zfile.module.diagnostic.model.enums;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 单项诊断的执行阶段；仅 FINISHED 阶段有诊断结论。
 *
 * @author zhaojun
 */
@Schema(description = "单项诊断执行阶段")
public enum DiagnosticItemState {

    /** 已排队，尚未开始执行。 */
    PENDING,

    /** 探针执行中。 */
    RUNNING,

    /** 探针已结束，结论可用。 */
    FINISHED

}