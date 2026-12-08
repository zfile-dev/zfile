package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.storage.model.bo.InitializationInfoBO;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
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

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

/**
 * {@link StorageSourceAuditRecorder} 单元测试。
 * <p>
 * 重点验证变更明细组装：变更字段顺序、敏感字段脱敏、新增 / 更新差异、初始化失败记为失败日志。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("StorageSourceAuditRecorder 单元测试")
class StorageSourceAuditRecorderTest {

    @Mock
    private AuditLogService auditLogService;

    @InjectMocks
    private StorageSourceAuditRecorder storageSourceAuditRecorder;

    @Nested
    @DisplayName("recordSave")
    class RecordSaveTest {

        @Test
        @DisplayName("更新存储源应仅记录变更字段并对敏感配置脱敏")
        void recordSave_update_shouldRecordChangedFieldsAndMaskSecrets() {
            StorageSource oldStorageSource = createStorageSource(1, "local");
            oldStorageSource.setEnable(true);
            StorageSource dbResult = createStorageSource(1, "local");
            dbResult.setEnable(false);

            String oldAccessKey = "old-" + "access-key-value";
            String newAccessKey = "new-" + "access-key-value";
            String oldPrivateKey = "old-private-key-value";
            String newPrivateKey = "new-private-key-value";
            String oldPassphrase = "old-passphrase-value";
            String newPassphrase = "new-passphrase-value";

            List<StorageSourceConfig> oldConfigList = List.of(
                    createConfig("bucketName", "old-bucket"),
                    createConfig("accessKey", oldAccessKey),
                    createConfig("privateKey", oldPrivateKey),
                    createConfig("passphrase", oldPassphrase),
                    createConfig("proxyTokenTime", "3600"));
            List<StorageSourceConfig> newConfigList = List.of(
                    createConfig("bucketName", "new-bucket"),
                    createConfig("accessKey", newAccessKey),
                    createConfig("privateKey", newPrivateKey),
                    createConfig("passphrase", newPassphrase),
                    createConfig("proxyTokenTime", "7200"));

            storageSourceAuditRecorder.recordSave(false, 1, oldStorageSource, dbResult,
                    oldConfigList, newConfigList, null);

            Map<String, Object> detail = captureSuccessDetail(AuditLogActionEnum.STORAGE_UPDATE, 1, "更新存储源");
            assertEquals(List.of("enable", "accessKey", "bucketName", "passphrase", "privateKey", "proxyTokenTime"),
                    detail.get("changedFields"));
            assertEquals("local", detail.get("key"));
            assertEquals(StorageTypeEnum.LOCAL, detail.get("type"));

            Map<String, Object> enableChange = getAuditChange(detail, "enable");
            assertEquals(true, enableChange.get("oldValue"));
            assertEquals(false, enableChange.get("newValue"));

            Map<String, Object> bucketChange = getAuditChange(detail, "bucketName");
            assertEquals("old-bucket", bucketChange.get("oldValue"));
            assertEquals("new-bucket", bucketChange.get("newValue"));

            Map<String, Object> accessKeyChange = getAuditChange(detail, "accessKey");
            assertEquals("***", accessKeyChange.get("oldValue"));
            assertEquals("***", accessKeyChange.get("newValue"));

            Map<String, Object> privateKeyChange = getAuditChange(detail, "privateKey");
            assertEquals("***", privateKeyChange.get("oldValue"));
            assertEquals("***", privateKeyChange.get("newValue"));

            Map<String, Object> passphraseChange = getAuditChange(detail, "passphrase");
            assertEquals("***", passphraseChange.get("oldValue"));
            assertEquals("***", passphraseChange.get("newValue"));

            Map<String, Object> proxyTokenTimeChange = getAuditChange(detail, "proxyTokenTime");
            assertEquals("3600", proxyTokenTimeChange.get("oldValue"));
            assertEquals("7200", proxyTokenTimeChange.get("newValue"));

            String detailText = detail.toString();
            assertTrue(detailText.contains("new-bucket"));
            assertTrue(detailText.contains("7200"));
            assertFalse(detailText.contains(oldAccessKey));
            assertFalse(detailText.contains(newAccessKey));
            assertFalse(detailText.contains(oldPrivateKey));
            assertFalse(detailText.contains(newPrivateKey));
            assertFalse(detailText.contains(oldPassphrase));
            assertFalse(detailText.contains(newPassphrase));
        }

        @Test
        @DisplayName("新增存储源初始化失败时应记为失败日志并附带初始化错误")
        void recordSave_createInitFailed_shouldRecordFailLog() {
            StorageSource dbResult = createStorageSource(2, "local");
            dbResult.setEnable(true);
            List<StorageSourceConfig> newConfigList = List.of(createConfig("bucketName", "create-bucket"));
            InitializationInfoBO initInfo = InitializationInfoBO.fail("连接失败");

            storageSourceAuditRecorder.recordSave(true, 2, null, dbResult,
                    Collections.emptyList(), newConfigList, initInfo);

            Map<String, Object> detail = captureFailDetail(AuditLogActionEnum.STORAGE_CREATE, 2, "创建存储源");
            assertEquals(false, detail.get("initSuccess"));
            assertTrue(detail.containsKey("initError"));

            Map<String, Object> enableChange = getAuditChange(detail, "enable");
            assertNull(enableChange.get("oldValue"));
            assertEquals(true, enableChange.get("newValue"));

            Map<String, Object> bucketChange = getAuditChange(detail, "bucketName");
            assertNull(bucketChange.get("oldValue"));
            assertEquals("create-bucket", bucketChange.get("newValue"));
        }

        @Test
        @DisplayName("新增存储源初始化成功时应记为成功日志")
        void recordSave_createInitSuccess_shouldRecordSuccessLog() {
            StorageSource dbResult = createStorageSource(3, "local");
            dbResult.setEnable(true);
            List<StorageSourceConfig> newConfigList = List.of(createConfig("bucketName", "ok-bucket"));

            storageSourceAuditRecorder.recordSave(true, 3, null, dbResult,
                    Collections.emptyList(), newConfigList, InitializationInfoBO.success());

            Map<String, Object> detail = captureSuccessDetail(AuditLogActionEnum.STORAGE_CREATE, 3, "创建存储源");
            assertEquals(true, detail.get("initSuccess"));
            assertFalse(detail.containsKey("initError"));
        }

    }

    @Nested
    @DisplayName("recordDelete / recordCopy")
    class RecordDeleteAndCopyTest {

        @Test
        @DisplayName("删除存储源记录成功审计日志")
        void recordDelete_shouldRecordSuccessLog() {
            StorageSource storageSource = createStorageSource(5, "local");

            storageSourceAuditRecorder.recordDelete(5, storageSource);

            verify(auditLogService).success(AuditLogActionEnum.STORAGE_DELETE, "STORAGE", 5,
                    "测试存储源", "删除存储源");
        }

        @Test
        @DisplayName("复制存储源记录来源与目标 ID")
        void recordCopy_shouldRecordSourceAndTargetId() {
            StorageSource dbSaveResult = createStorageSource(8, "local-copy");

            storageSourceAuditRecorder.recordCopy(5, 8, dbSaveResult);

            verify(auditLogService).success(AuditLogActionEnum.STORAGE_COPY, "STORAGE", 8,
                    "测试存储源", "复制存储源", Map.of("fromStorageId", 5, "toStorageId", 8));
        }

    }

    @Nested
    @DisplayName("recordCompatibilityReadme")
    class RecordCompatibilityReadmeTest {

        @ParameterizedTest(name = "{0} -> {1}: {2}")
        @CsvSource({
                "false, true, 启用读取 readme.md",
                "true, false, 停用读取 readme.md"
        })
        @DisplayName("切换读取 readme.md 的开关时应记录对应文案和变更明细")
        void recordCompatibilityReadme_toggle_shouldRecordSummaryAndChange(boolean oldValue, boolean newValue,
                                                                           String summary) {
            StorageSource storageSource = createStorageSource(9, "local");

            storageSourceAuditRecorder.recordCompatibilityReadme(9, storageSource, oldValue, newValue);

            verify(auditLogService).success(AuditLogActionEnum.STORAGE_UPDATE, "STORAGE", 9,
                    "测试存储源", summary, Map.of(
                            "changedFields", List.of("compatibilityReadme"),
                            "changes", List.of(Map.of(
                                    "field", "compatibilityReadme",
                                    "oldValue", oldValue,
                                    "newValue", newValue))));
        }

    }

    private StorageSource createStorageSource(Integer id, String key) {
        StorageSource storageSource = new StorageSource();
        storageSource.setId(id);
        storageSource.setKey(key);
        storageSource.setName("测试存储源");
        storageSource.setType(StorageTypeEnum.LOCAL);
        storageSource.setCompatibilityReadme(true);
        return storageSource;
    }

    private StorageSourceConfig createConfig(String name, String value) {
        StorageSourceConfig config = new StorageSourceConfig();
        config.setName(name);
        config.setValue(value);
        config.setType(StorageTypeEnum.LOCAL);
        config.setStorageId(1);
        return config;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> getAuditChange(Map<String, Object> detail, String fieldName) {
        List<Map<String, Object>> changes = (List<Map<String, Object>>) detail.get("changes");
        return changes.stream()
                .filter(change -> fieldName.equals(change.get("field")))
                .findFirst()
                .orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> captureSuccessDetail(AuditLogActionEnum action, Integer storageId, String summary) {
        ArgumentCaptor<Object> detailCaptor = ArgumentCaptor.forClass(Object.class);
        verify(auditLogService).success(eq(action), eq("STORAGE"), eq(storageId),
                eq("测试存储源"), eq(summary), detailCaptor.capture());
        return (Map<String, Object>) detailCaptor.getValue();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> captureFailDetail(AuditLogActionEnum action, Integer storageId, String summary) {
        ArgumentCaptor<Object> detailCaptor = ArgumentCaptor.forClass(Object.class);
        verify(auditLogService).fail(eq(action), eq("STORAGE"), eq(storageId),
                eq("测试存储源"), eq(summary), detailCaptor.capture());
        return (Map<String, Object>) detailCaptor.getValue();
    }

}