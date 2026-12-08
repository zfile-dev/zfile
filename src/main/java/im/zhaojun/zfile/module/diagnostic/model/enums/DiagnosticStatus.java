package im.zhaojun.zfile.module.diagnostic.model.enums;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * @author zhaojun
 */
@Schema(description = "系统诊断状态")
public enum DiagnosticStatus {

    /** 检测正常。 */
    HEALTHY,

    /** 检测完成，但存在需要管理员确认的风险。 */
    WARNING,

    /** 检测失败或发现明确不可用配置。 */
    FAILED,

    /** 功能未配置、未启用或当前环境不适用。 */
    SKIPPED

}