package im.zhaojun.zfile.module.config.event;

import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.model.entity.SystemConfig;
import im.zhaojun.zfile.module.config.service.SystemConfigLoader;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

/**
 * {@link SystemConfigAfterCommitHandler} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("SystemConfigAfterCommitHandler 单元测试")
class SystemConfigAfterCommitHandlerTest {

    @Mock
    private SystemConfigRuntimeModifyHandlerChain systemConfigRuntimeModifyHandlerChain;

    @Mock
    private SystemConfigLoader systemConfigLoader;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @Mock
    private AuditLogService auditLogService;

    @InjectMocks
    private SystemConfigAfterCommitHandler systemConfigAfterCommitHandler;

    @Nested
    @DisplayName("onSystemConfigUpdated")
    class OnSystemConfigUpdatedTest {

        @Test
        @DisplayName("有变更时应刷新运行时配置并发布最新配置事件")
        void onSystemConfigUpdated_hasChanges_publishChangedEvent() {
            SystemConfigChange systemConfigChange = new SystemConfigChange(
                    createSystemConfig("siteName", "旧站点名"),
                    createSystemConfig("siteName", "新站点名"));
            SystemConfigUpdatedEvent event = new SystemConfigUpdatedEvent(this, List.of(systemConfigChange));

            SystemConfigDTO latestConfig = new SystemConfigDTO();
            latestConfig.setSiteName("新站点名");
            when(systemConfigLoader.loadSystemConfig()).thenReturn(latestConfig);

            systemConfigAfterCommitHandler.onSystemConfigUpdated(event);

            verify(systemConfigRuntimeModifyHandlerChain).execute(List.of(systemConfigChange));

            ArgumentCaptor<SystemConfigChangedEvent> eventArgumentCaptor = ArgumentCaptor.forClass(SystemConfigChangedEvent.class);
            verify(applicationEventPublisher).publishEvent(eventArgumentCaptor.capture());
            assertSame(latestConfig, eventArgumentCaptor.getValue().getSystemConfigDTO());
            Map<String, Object> detail = captureConfigAuditDetail();
            assertEquals(List.of("siteName"), detail.get("changedFields"));
            Map<String, Object> siteNameChange = getAuditChange(detail, "siteName");
            assertEquals("旧站点名", siteNameChange.get("oldValue"));
            assertEquals("新站点名", siteNameChange.get("newValue"));
        }

        @Test
        @DisplayName("只有系统内部字段变更时仍应刷新运行时配置但不写审计日志")
        void onSystemConfigUpdated_onlyInternalChanges_skipAuditLog() {
            SystemConfigChange dnsCheckChange = new SystemConfigChange(
                    createSystemConfig("dnsLastCheckDetails", "{\"checkTime\":1}"),
                    createSystemConfig("dnsLastCheckDetails", "{\"checkTime\":2}"));
            SystemConfigChange installedChange = new SystemConfigChange(
                    createSystemConfig("installed", "false"),
                    createSystemConfig("installed", "true"));
            List<SystemConfigChange> changes = List.of(dnsCheckChange, installedChange);
            SystemConfigUpdatedEvent event = new SystemConfigUpdatedEvent(this, changes);
            SystemConfigDTO latestConfig = new SystemConfigDTO();
            when(systemConfigLoader.loadSystemConfig()).thenReturn(latestConfig);

            systemConfigAfterCommitHandler.onSystemConfigUpdated(event);

            verify(systemConfigRuntimeModifyHandlerChain).execute(changes);
            verify(applicationEventPublisher).publishEvent(any(SystemConfigChangedEvent.class));
            verifyNoInteractions(auditLogService);
        }

        @Test
        @DisplayName("内部字段和用户字段混合变更时应只审计用户字段")
        void onSystemConfigUpdated_mixedChanges_auditOnlyUserChanges() {
            SystemConfigChange dnsCheckChange = new SystemConfigChange(
                    createSystemConfig("dnsLastCheckDetails", null),
                    createSystemConfig("dnsLastCheckDetails", "{\"status\":\"success\"}"));
            SystemConfigChange siteNameChange = new SystemConfigChange(
                    createSystemConfig("siteName", "旧站点名"),
                    createSystemConfig("siteName", "新站点名"));
            List<SystemConfigChange> changes = List.of(dnsCheckChange, siteNameChange);
            SystemConfigUpdatedEvent event = new SystemConfigUpdatedEvent(this, changes);
            when(systemConfigLoader.loadSystemConfig()).thenReturn(new SystemConfigDTO());

            systemConfigAfterCommitHandler.onSystemConfigUpdated(event);

            verify(systemConfigRuntimeModifyHandlerChain).execute(changes);
            verify(applicationEventPublisher).publishEvent(any(SystemConfigChangedEvent.class));
            Map<String, Object> detail = captureConfigAuditDetail();
            assertEquals(List.of("siteName"), detail.get("changedFields"));
            assertFalse(detail.toString().contains("dnsLastCheckDetails"));
            Map<String, Object> siteNameAuditChange = getAuditChange(detail, "siteName");
            assertEquals("旧站点名", siteNameAuditChange.get("oldValue"));
            assertEquals("新站点名", siteNameAuditChange.get("newValue"));
        }

        @Test
        @DisplayName("敏感配置变更写审计日志时应脱敏")
        void onSystemConfigUpdated_sensitiveChange_maskValue() {
            String oldSecret = "old-secret-value";
            String newSecret = "new-secret-value";
            SystemConfigChange systemConfigChange = new SystemConfigChange(
                    createSystemConfig("loginTurnstileSecretKey", oldSecret),
                    createSystemConfig("loginTurnstileSecretKey", newSecret));
            SystemConfigUpdatedEvent event = new SystemConfigUpdatedEvent(this, List.of(systemConfigChange));
            when(systemConfigLoader.loadSystemConfig()).thenReturn(new SystemConfigDTO());

            systemConfigAfterCommitHandler.onSystemConfigUpdated(event);

            Map<String, Object> detail = captureConfigAuditDetail();
            assertEquals(List.of("loginTurnstileSecretKey"), detail.get("changedFields"));
            Map<String, Object> secretChange = getAuditChange(detail, "loginTurnstileSecretKey");
            assertEquals("***", secretChange.get("oldValue"));
            assertEquals("***", secretChange.get("newValue"));
            assertFalse(detail.toString().contains(oldSecret));
            assertFalse(detail.toString().contains(newSecret));
        }

        @Test
        @DisplayName("token 时间类配置变更写审计日志时不应被误脱敏")
        void onSystemConfigUpdated_tokenMetadataChange_keepValue() {
            SystemConfigChange systemConfigChange = new SystemConfigChange(
                    createSystemConfig("proxyTokenTime", "3600"),
                    createSystemConfig("proxyTokenTime", "7200"));
            SystemConfigUpdatedEvent event = new SystemConfigUpdatedEvent(this, List.of(systemConfigChange));
            when(systemConfigLoader.loadSystemConfig()).thenReturn(new SystemConfigDTO());

            systemConfigAfterCommitHandler.onSystemConfigUpdated(event);

            Map<String, Object> detail = captureConfigAuditDetail();
            Map<String, Object> tokenTimeChange = getAuditChange(detail, "proxyTokenTime");
            assertEquals("3600", tokenTimeChange.get("oldValue"));
            assertEquals("7200", tokenTimeChange.get("newValue"));
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
                "auditLogEnabled|true|false",
                "auditLogRetentionDays|90|30",
                "auditLogDisabledTypes|[]|[\"CONFIG\"]",
                "auditLogDisabledActions|[]|[\"CONFIG_UPDATE\"]"
        })
        @DisplayName("审计配置项变更应强制写入配置变更审计")
        void onSystemConfigUpdated_auditConfigChanged_shouldForceAudit(String key, String oldValue, String newValue) {
            SystemConfigChange systemConfigChange = new SystemConfigChange(
                    createSystemConfig(key, oldValue),
                    createSystemConfig(key, newValue));
            SystemConfigUpdatedEvent event = new SystemConfigUpdatedEvent(this, List.of(systemConfigChange));
            when(systemConfigLoader.loadSystemConfig()).thenReturn(new SystemConfigDTO());

            systemConfigAfterCommitHandler.onSystemConfigUpdated(event);

            Map<String, Object> detail = captureForceConfigAuditDetail();
            assertEquals(List.of(key), detail.get("changedFields"));
            Map<String, Object> change = getAuditChange(detail, key);
            assertEquals(oldValue, change.get("oldValue"));
            assertEquals(newValue, change.get("newValue"));
            verify(auditLogService, never()).success(eq(AuditLogActionEnum.CONFIG_UPDATE), any(), any(), any(), any(), any());
        }

        @Test
        @DisplayName("普通配置变更不应强制绕过审计开关")
        void onSystemConfigUpdated_normalChange_shouldNotForceAudit() {
            SystemConfigChange systemConfigChange = new SystemConfigChange(
                    createSystemConfig("siteName", "旧站点名"),
                    createSystemConfig("siteName", "新站点名"));
            SystemConfigUpdatedEvent event = new SystemConfigUpdatedEvent(this, List.of(systemConfigChange));
            when(systemConfigLoader.loadSystemConfig()).thenReturn(new SystemConfigDTO());

            systemConfigAfterCommitHandler.onSystemConfigUpdated(event);

            captureConfigAuditDetail();
            verify(auditLogService, never()).successForce(eq(AuditLogActionEnum.CONFIG_UPDATE),
                    any(), any(), any(), any(), any());
        }

        @Test
        @DisplayName("配置值写审计日志时应截断预览")
        void onSystemConfigUpdated_longChange_truncateValue() {
            String oldValue = "a".repeat(250);
            String newValue = "b".repeat(250);
            SystemConfigChange systemConfigChange = new SystemConfigChange(
                    createSystemConfig("siteAnnouncement", oldValue),
                    createSystemConfig("siteAnnouncement", newValue));
            SystemConfigUpdatedEvent event = new SystemConfigUpdatedEvent(this, List.of(systemConfigChange));
            when(systemConfigLoader.loadSystemConfig()).thenReturn(new SystemConfigDTO());

            systemConfigAfterCommitHandler.onSystemConfigUpdated(event);

            Map<String, Object> detail = captureConfigAuditDetail();
            Map<String, Object> change = getAuditChange(detail, "siteAnnouncement");
            assertEquals(203, ((String) change.get("oldValue")).length());
            assertEquals(203, ((String) change.get("newValue")).length());
            assertTrue(((String) change.get("oldValue")).endsWith("..."));
            assertTrue(((String) change.get("newValue")).endsWith("..."));
        }

        @Test
        @DisplayName("无变更时应跳过后续处理")
        void onSystemConfigUpdated_noChanges_skip() {
            SystemConfigUpdatedEvent event = new SystemConfigUpdatedEvent(this, Collections.emptyList());

            systemConfigAfterCommitHandler.onSystemConfigUpdated(event);

            verifyNoInteractions(systemConfigRuntimeModifyHandlerChain, systemConfigLoader, applicationEventPublisher);
            verifyNoInteractions(auditLogService);
        }

        private SystemConfig createSystemConfig(String name, String value) {
            SystemConfig systemConfig = new SystemConfig();
            systemConfig.setName(name);
            systemConfig.setValue(value);
            systemConfig.setTitle(name);
            return systemConfig;
        }

        @SuppressWarnings("unchecked")
        private Map<String, Object> captureConfigAuditDetail() {
            ArgumentCaptor<Object> detailCaptor = ArgumentCaptor.forClass(Object.class);
            verify(auditLogService).success(eq(AuditLogActionEnum.CONFIG_UPDATE), eq("SYSTEM_CONFIG"), isNull(),
                    eq("系统配置"), eq("系统配置已更新"), detailCaptor.capture());
            return (Map<String, Object>) detailCaptor.getValue();
        }

        @SuppressWarnings("unchecked")
        private Map<String, Object> captureForceConfigAuditDetail() {
            ArgumentCaptor<Object> detailCaptor = ArgumentCaptor.forClass(Object.class);
            verify(auditLogService).successForce(eq(AuditLogActionEnum.CONFIG_UPDATE), eq("SYSTEM_CONFIG"), isNull(),
                    eq("系统配置"), eq("系统配置已更新"), detailCaptor.capture());
            return (Map<String, Object>) detailCaptor.getValue();
        }

        @SuppressWarnings("unchecked")
        private Map<String, Object> getAuditChange(Map<String, Object> detail, String fieldName) {
            List<Map<String, Object>> changes = (List<Map<String, Object>>) detail.get("changes");
            return changes.stream()
                    .filter(change -> fieldName.equals(change.get("field")))
                    .findFirst()
                    .orElseThrow();
        }

    }

}