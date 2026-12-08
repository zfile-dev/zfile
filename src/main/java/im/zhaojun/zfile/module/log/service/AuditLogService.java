package im.zhaojun.zfile.module.log.service;

import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.model.enums.AuditLogResultEnum;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

/**
 * 审计日志埋点入口。业务代码只调用本类，记录交给 {@link AuditLogSink}。
 * 在写事务内调用时，实现须在事务结束后写入，调用方无需区分。
 *
 * @author zhaojun
 */
@Service
public class AuditLogService {

    @Resource
    private AuditLogSink auditLogSink;

    /**
     * 记录成功审计日志.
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
     */
    public void success(AuditLogActionEnum action, String resourceType, Object resourceId,
                        String resourceName, String summary) {
        auditLogSink.record(action, AuditLogResultEnum.SUCCESS, resourceType, resourceId, resourceName, summary, null);
    }

    /**
     * 记录成功审计日志.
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
     *          详情
     */
    public void success(AuditLogActionEnum action, String resourceType, Object resourceId,
                        String resourceName, String summary, Object detail) {
        auditLogSink.record(action, AuditLogResultEnum.SUCCESS, resourceType, resourceId, resourceName, summary, detail);
    }

    /**
     * 强制记录成功审计日志，绕过审计总开关、类型和动作屏蔽。
     * 审计开关自身的变更必须使用本方法，否则关闭审计的那次操作不会留痕。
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
     *          详情
     */
    public void successForce(AuditLogActionEnum action, String resourceType, Object resourceId,
                             String resourceName, String summary, Object detail) {
        auditLogSink.recordForce(action, resourceType, resourceId, resourceName, summary, detail);
    }

    /**
     * 记录失败审计日志.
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
     */
    public void fail(AuditLogActionEnum action, String resourceType, Object resourceId,
                     String resourceName, String summary) {
        auditLogSink.record(action, AuditLogResultEnum.FAIL, resourceType, resourceId, resourceName, summary, null);
    }

    /**
     * 记录失败审计日志.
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
     *          详情
     */
    public void fail(AuditLogActionEnum action, String resourceType, Object resourceId,
                     String resourceName, String summary, Object detail) {
        auditLogSink.record(action, AuditLogResultEnum.FAIL, resourceType, resourceId, resourceName, summary, detail);
    }

}