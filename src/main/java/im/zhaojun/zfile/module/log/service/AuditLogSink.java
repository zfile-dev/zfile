package im.zhaojun.zfile.module.log.service;

import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.model.enums.AuditLogResultEnum;

/**
 * 审计日志落地方式。{@link AuditLogService} 把业务埋点转交给当前生效的实现。
 *
 * @author zhaojun
 */
public interface AuditLogSink {

    /**
     * 按审计开关、类型和动作屏蔽规则记录审计日志。
     *
     * @param   action
     *          审计动作
     * @param   result
     *          操作结果
     * @param   resourceType
     *          资源类型
     * @param   resourceId
     *          资源 ID
     * @param   resourceName
     *          资源名称
     * @param   summary
     *          摘要
     * @param   detail
     *          详情，非字符串时序列化为 JSON
     */
    void record(AuditLogActionEnum action, AuditLogResultEnum result, String resourceType, Object resourceId,
                String resourceName, String summary, Object detail);

    /**
     * 绕过审计开关、类型和动作屏蔽，记录成功审计日志。
     *
     * @param   action
     *          审计动作
     * @param   resourceType
     *          资源类型
     * @param   resourceId
     *          资源 ID
     * @param   resourceName
     *          资源名称
     * @param   summary
     *          摘要
     * @param   detail
     *          详情，非字符串时序列化为 JSON
     */
    void recordForce(AuditLogActionEnum action, String resourceType, Object resourceId,
                     String resourceName, String summary, Object detail);

    default void recordForceResult(AuditLogActionEnum action, AuditLogResultEnum result, String resourceType,
                                   Object resourceId, String resourceName, String summary, Object detail) {
        record(action, result, resourceType, resourceId, resourceName, summary, detail);
    }

}