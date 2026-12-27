package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import im.zhaojun.zfile.module.storage.model.bo.InitializationInfoBO;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * 存储源审计日志录入器。
 *
 * @author zhaojun
 */
@Component
public class StorageSourceAuditRecorder {

    @Resource
    private AuditLogService auditLogService;

    /**
     * 记录删除存储源审计日志。
     *
     * @param   id
     *          存储源 ID
     * @param   storageSource
     *          被删除的存储源
     */
    public void recordDelete(Integer id, StorageSource storageSource) {
        auditLogService.success(AuditLogActionEnum.STORAGE_DELETE, "STORAGE", id,
                storageSource.getName(), "删除存储源");
    }

    /**
     * 记录启用存储源审计日志。
     *
     * @param   id
     *          存储源 ID
     * @param   storageSource
     *          被启用的存储源
     * @param   oldEnable
     *          更新前启用状态
     */
    public void recordEnable(Integer id, StorageSource storageSource, Boolean oldEnable) {
        auditLogService.success(AuditLogActionEnum.STORAGE_ENABLE, "STORAGE", id,
                storageSource.getName(), "启用存储源",
                AuditValueFormatter.buildChangeDetail("enable", oldEnable, true));
    }

    /**
     * 记录停用存储源审计日志。
     *
     * @param   id
     *          存储源 ID
     * @param   storageSource
     *          被停用的存储源
     * @param   oldEnable
     *          更新前启用状态
     */
    public void recordDisable(Integer id, StorageSource storageSource, Boolean oldEnable) {
        auditLogService.success(AuditLogActionEnum.STORAGE_DISABLE, "STORAGE", id,
                storageSource.getName(), "停用存储源",
                AuditValueFormatter.buildChangeDetail("enable", oldEnable, false));
    }

    /**
     * 记录存储源读取 readme.md 开关的变更。
     *
     * @param   id
     *          存储源 ID
     * @param   storageSource
     *          被修改的存储源
     * @param   status
     *          读取 readme.md 的开关状态
     * @param   oldStatus
     *          更新前的开关状态
     */
    public void recordCompatibilityReadme(Integer id, StorageSource storageSource,
                                          Boolean oldStatus, Boolean status) {
        auditLogService.success(AuditLogActionEnum.STORAGE_UPDATE, "STORAGE", id,
                storageSource.getName(),
                Boolean.TRUE.equals(status) ? "启用读取 readme.md" : "停用读取 readme.md",
                AuditValueFormatter.buildChangeDetail("compatibilityReadme", oldStatus, status));
    }

    /**
     * 记录复制存储源审计日志。
     *
     * @param   fromStorageId
     *          复制来源存储源 ID
     * @param   newStorageId
     *          新存储源 ID
     * @param   dbSaveResult
     *          新存储源实体
     */
    public void recordCopy(Integer fromStorageId, Integer newStorageId, StorageSource dbSaveResult) {
        auditLogService.success(AuditLogActionEnum.STORAGE_COPY, "STORAGE", newStorageId,
                dbSaveResult.getName(), "复制存储源",
                Map.of("fromStorageId", fromStorageId, "toStorageId", newStorageId));
    }

    /**
     * 记录保存（创建 / 更新）存储源审计日志，初始化失败时记为失败日志。
     *
     * @param   isSave
     *          是否新增
     * @param   storageId
     *          存储源 ID
     * @param   oldStorageSource
     *          更新前存储源（新增时为 null）
     * @param   dbResult
     *          保存后存储源
     * @param   oldConfigList
     *          更新前参数列表
     * @param   newConfigList
     *          保存后参数列表
     * @param   initializationInfo
     *          初始化结果（停用时为 null）
     */
    public void recordSave(boolean isSave, Integer storageId,
                           StorageSource oldStorageSource,
                           StorageSource dbResult,
                           List<StorageSourceConfig> oldConfigList,
                           List<StorageSourceConfig> newConfigList,
                           InitializationInfoBO initializationInfo) {
        AuditLogActionEnum action = isSave ? AuditLogActionEnum.STORAGE_CREATE : AuditLogActionEnum.STORAGE_UPDATE;
        String summary = isSave ? "创建存储源" : "更新存储源";
        Map<String, Object> detail = buildStorageAuditDetail(isSave, oldStorageSource, dbResult,
                oldConfigList, newConfigList, initializationInfo);
        if (initializationInfo != null && !initializationInfo.isSuccess()) {
            auditLogService.fail(action, "STORAGE", storageId, dbResult.getName(), summary, detail);
            return;
        }
        auditLogService.success(action, "STORAGE", storageId, dbResult.getName(), summary, detail);
    }

    private Map<String, Object> buildStorageAuditDetail(boolean isSave,
                                                        StorageSource oldStorageSource,
                                                        StorageSource dbResult,
                                                        List<StorageSourceConfig> oldConfigList,
                                                        List<StorageSourceConfig> newConfigList,
                                                        InitializationInfoBO initializationInfo) {
        Map<String, Object> detail = new LinkedHashMap<>();
        List<Map<String, Object>> changes = buildStorageChanges(isSave, oldStorageSource, dbResult,
                oldConfigList, newConfigList);
        detail.put("key", dbResult.getKey());
        detail.put("type", dbResult.getType());
        detail.putAll(AuditValueFormatter.buildChangeDetail(changes));
        if (initializationInfo != null) {
            detail.put("initSuccess", initializationInfo.isSuccess());
            if (!initializationInfo.isSuccess()) {
                detail.put("initError", LogSanitizer.summarize(initializationInfo.getMsg()));
            }
        }
        return detail;
    }

    private List<Map<String, Object>> buildStorageChanges(boolean isSave,
                                                          StorageSource oldStorageSource,
                                                          StorageSource dbResult,
                                                          List<StorageSourceConfig> oldConfigList,
                                                          List<StorageSourceConfig> newConfigList) {
        List<Map<String, Object>> changes = new ArrayList<>();
        addStorageFieldChanges(changes, isSave, oldStorageSource, dbResult);
        addConfigChanges(changes, isSave, oldConfigList, newConfigList);
        return changes;
    }

    private void addStorageFieldChanges(List<Map<String, Object>> changes,
                                        boolean isSave,
                                        StorageSource oldStorageSource,
                                        StorageSource dbResult) {
        if (isSave || oldStorageSource == null) {
            addPresentFieldChange(changes, "name", dbResult.getName());
            addPresentFieldChange(changes, "key", dbResult.getKey());
            addPresentFieldChange(changes, "mountPath", dbResult.getMountPath());
            addPresentFieldChange(changes, "remark", dbResult.getRemark());
            addPresentFieldChange(changes, "type", dbResult.getType());
            addPresentFieldChange(changes, "enable", dbResult.getEnable());
            addPresentFieldChange(changes, "searchEnable", dbResult.getSearchEnable());
            addPresentFieldChange(changes, "searchMode", dbResult.getSearchMode());
            addPresentFieldChange(changes, "orderNum", dbResult.getOrderNum());
            addPresentFieldChange(changes, "galleryMode", dbResult.getGalleryMode());
            addPresentFieldChange(changes, "galleryAutoRatio", dbResult.getGalleryAutoRatio());
            addPresentFieldChange(changes, "galleryAutoMinImageCount", dbResult.getGalleryAutoMinImageCount());
            addPresentFieldChange(changes, "compatibilityReadme", dbResult.getCompatibilityReadme());
            return;
        }

        AuditValueFormatter.addChange(changes, "name", oldStorageSource.getName(), dbResult.getName());
        AuditValueFormatter.addChange(changes, "key", oldStorageSource.getKey(), dbResult.getKey());
        AuditValueFormatter.addChange(changes, "mountPath", oldStorageSource.getMountPath(), dbResult.getMountPath());
        AuditValueFormatter.addChange(changes, "remark", oldStorageSource.getRemark(), dbResult.getRemark());
        AuditValueFormatter.addChange(changes, "type", oldStorageSource.getType(), dbResult.getType());
        AuditValueFormatter.addChange(changes, "enable", oldStorageSource.getEnable(), dbResult.getEnable());
        AuditValueFormatter.addChange(changes, "searchEnable", oldStorageSource.getSearchEnable(), dbResult.getSearchEnable());
        AuditValueFormatter.addChange(changes, "searchMode", oldStorageSource.getSearchMode(), dbResult.getSearchMode());
        AuditValueFormatter.addChange(changes, "orderNum", oldStorageSource.getOrderNum(), dbResult.getOrderNum());
        AuditValueFormatter.addChange(changes, "galleryMode",
                oldStorageSource.getGalleryMode(), dbResult.getGalleryMode());
        AuditValueFormatter.addChange(changes, "galleryAutoRatio",
                oldStorageSource.getGalleryAutoRatio(), dbResult.getGalleryAutoRatio());
        AuditValueFormatter.addChange(changes, "galleryAutoMinImageCount",
                oldStorageSource.getGalleryAutoMinImageCount(), dbResult.getGalleryAutoMinImageCount());
        AuditValueFormatter.addChange(changes, "compatibilityReadme",
                oldStorageSource.getCompatibilityReadme(), dbResult.getCompatibilityReadme());
    }

    private void addPresentFieldChange(List<Map<String, Object>> changes, String fieldName, Object value) {
        if (value != null) {
            changes.add(AuditValueFormatter.buildChange(fieldName, null, value));
        }
    }

    private void addConfigChanges(List<Map<String, Object>> changes,
                                  boolean isSave,
                                  List<StorageSourceConfig> oldConfigList,
                                  List<StorageSourceConfig> newConfigList) {
        Map<String, String> newConfigMap = toConfigValueMap(newConfigList);
        if (isSave) {
            newConfigMap.forEach((name, value) -> changes.add(AuditValueFormatter.buildChange(name, null, value)));
            return;
        }

        Map<String, String> oldConfigMap = toConfigValueMap(oldConfigList);
        Set<String> names = new TreeSet<>();
        names.addAll(oldConfigMap.keySet());
        names.addAll(newConfigMap.keySet());
        names.forEach(name -> AuditValueFormatter.addChange(changes, name,
                oldConfigMap.get(name), newConfigMap.get(name)));
    }

    private Map<String, String> toConfigValueMap(List<StorageSourceConfig> configList) {
        Map<String, String> result = new TreeMap<>();
        if (configList == null) {
            return result;
        }
        for (StorageSourceConfig config : configList) {
            if (config.getName() != null) {
                result.put(config.getName(), config.getValue());
            }
        }
        return result;
    }

}