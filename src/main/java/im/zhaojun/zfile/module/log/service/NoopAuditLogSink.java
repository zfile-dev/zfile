package im.zhaojun.zfile.module.log.service;

import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.model.enums.AuditLogResultEnum;
import org.springframework.stereotype.Component;

/**
 * 不记录审计日志的默认实现，没有其他 {@link AuditLogSink} 时生效。
 *
 * @author zhaojun
 */
@Component
public class NoopAuditLogSink implements AuditLogSink {

    @Override
    public void record(AuditLogActionEnum action, AuditLogResultEnum result, String resourceType, Object resourceId,
                       String resourceName, String summary, Object detail) {
    }

    @Override
    public void recordForce(AuditLogActionEnum action, String resourceType, Object resourceId,
                            String resourceName, String summary, Object detail) {
    }

}