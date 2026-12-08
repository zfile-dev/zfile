package im.zhaojun.zfile.module.config.event;

import im.zhaojun.zfile.core.util.CollectionUtils;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigLoader;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 系统配置事务提交后的处理器。
 *
 * @author zhaojun
 */
@Slf4j
@Component
public class SystemConfigAfterCommitHandler {

    private static final String INTERNAL_INSTALLED_KEY = "installed";

    private static final String INTERNAL_DNS_LAST_CHECK_KEY = "dnsLastCheckDetails";

    private static final List<String> AUDIT_CONFIG_KEYS = List.of(
            "auditLogEnabled",
            "auditLogRetentionDays",
            "auditLogDisabledTypes",
            "auditLogDisabledActions"
    );

    @Resource
    private SystemConfigRuntimeModifyHandlerChain systemConfigRuntimeModifyHandlerChain;

    @Resource
    private SystemConfigLoader systemConfigLoader;

    @Resource
    private ApplicationEventPublisher applicationEventPublisher;

    @Resource
    private AuditLogService auditLogService;

    /**
     * 在系统配置事务提交后刷新运行时配置并发布最新配置事件。
     *
     * @param   event
     *          系统配置更新事件
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onSystemConfigUpdated(SystemConfigUpdatedEvent event) {
        List<SystemConfigChange> changes = event.getChanges();
        if (CollectionUtils.isEmpty(changes)) {
            return;
        }

        List<String> changedKeys = changes.stream()
                .map(change -> change.originalSystemConfig().getName())
                .toList();

        log.info("系统配置事务已提交，开始刷新运行时配置，变更项: {}", changedKeys);

        try {
            systemConfigRuntimeModifyHandlerChain.execute(changes);
        } catch (Exception e) {
            log.error("系统配置事务已提交，但刷新运行时配置失败，变更项: {}", changedKeys, e);
            throw e;
        }

        SystemConfigDTO latestConfig = systemConfigLoader.loadSystemConfig();
        applicationEventPublisher.publishEvent(new SystemConfigChangedEvent(this, latestConfig));
        List<Map<String, Object>> auditChanges = buildConfigAuditChanges(changes);
        if (!CollectionUtils.isEmpty(auditChanges)) {
            // 审计开关自身变更用 successForce
            if (containsAuditConfigChange(auditChanges)) {
                auditLogService.successForce(AuditLogActionEnum.CONFIG_UPDATE, "SYSTEM_CONFIG", null,
                        "系统配置", "系统配置已更新", buildConfigAuditDetail(auditChanges));
            } else {
                auditLogService.success(AuditLogActionEnum.CONFIG_UPDATE, "SYSTEM_CONFIG", null,
                        "系统配置", "系统配置已更新", buildConfigAuditDetail(auditChanges));
            }
        }

        if (log.isDebugEnabled()) {
            log.debug("系统配置最新事件已发布，变更项: {}", changedKeys);
        }
    }

    private List<Map<String, Object>> buildConfigAuditChanges(List<SystemConfigChange> systemConfigChanges) {
        return systemConfigChanges.stream()
                .filter(change -> !isInternalConfigKey(change.originalSystemConfig().getName()))
                .map(change -> AuditValueFormatter.buildChange(change.originalSystemConfig().getName(),
                        change.originalSystemConfig().getValue(), change.newSystemConfig().getValue()))
                .toList();
    }

    private Map<String, Object> buildConfigAuditDetail(List<Map<String, Object>> changes) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("changedFields", changes.stream()
                .map(change -> (String) change.get("field"))
                .toList());
        detail.put("changes", changes);
        return detail;
    }

    private boolean isInternalConfigKey(String key) {
        return INTERNAL_INSTALLED_KEY.equals(key) || INTERNAL_DNS_LAST_CHECK_KEY.equals(key);
    }

    private boolean containsAuditConfigChange(List<Map<String, Object>> auditChanges) {
        return auditChanges.stream()
                .map(change -> (String) change.get("field"))
                .anyMatch(AUDIT_CONFIG_KEYS::contains);
    }

}