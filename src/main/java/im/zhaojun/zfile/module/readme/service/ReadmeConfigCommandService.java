package im.zhaojun.zfile.module.readme.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import im.zhaojun.zfile.module.readme.mapper.ReadmeConfigMapper;
import im.zhaojun.zfile.module.readme.model.entity.ReadmeConfig;
import im.zhaojun.zfile.module.storage.service.StorageRuleMatchModeAssembler;
import im.zhaojun.zfile.module.storage.service.StorageRuleMatcher;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 存储源 readme 配置命令服务，负责写入与缓存失效。
 *
 * @author zhaojun
 */
@Slf4j
@Service
@CacheConfig(cacheNames = "readmeConfig")
public class ReadmeConfigCommandService {

    @Resource
    private ReadmeConfigMapper readmeConfigMapper;

    @Resource
    private StorageRuleMatchModeAssembler storageRuleMatchModeAssembler;

    @Resource
    private AuditLogService auditLogService;

    /**
     * 全量替换存储源 readme 配置：同一事务内先删除原有配置，再插入新配置。
     * 表达式在写入前全部校验，任一条不合法则整批不保存。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   readmeConfigList
     *          存储源 readme 配置列表
     *
     * @throws  BizException
     *          规则表达式不合法，错误码 {@link ErrorCode#BIZ_BAD_REQUEST}
     */
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(key = "#storageId")
    public void batchSave(Integer storageId, List<ReadmeConfig> readmeConfigList) {
        readmeConfigList.forEach(storageRuleMatchModeAssembler::fillForPersist);
        StorageRuleMatcher.validateExpressions(readmeConfigList, "目录文档规则");

        List<ReadmeConfig> before = readmeConfigMapper.findByStorageId(storageId);
        int deleteSize = readmeConfigMapper.deleteByStorageId(storageId);
        log.info("批量保存存储源 ID 为 {} 的目录文档配置完成，原有 {} 条，本次保存 {} 条",
                storageId, deleteSize, readmeConfigList.size());

        readmeConfigList.forEach(readmeConfig -> {
            readmeConfig.setId(null);
            readmeConfig.setStorageId(storageId);
            readmeConfigMapper.insert(readmeConfig);

            if (log.isDebugEnabled()) {
                log.debug("新增目录文档, 存储源 ID: {}, 表达式: {}, 描述: {}, 显示模式: {}",
                        readmeConfig.getStorageId(), readmeConfig.getExpression(),
                        readmeConfig.getDescription(), readmeConfig.getDisplayMode().getValue());
            }
        });

        auditLogService.success(AuditLogActionEnum.STORAGE_README_UPDATE, "STORAGE", storageId,
                null, "更新存储源 README 配置，共 " + readmeConfigList.size() + " 条",
                AuditValueFormatter.buildChangeDetail("rules", snapshot(before), snapshot(readmeConfigList)));
    }

    private List<Map<String, Object>> snapshot(List<ReadmeConfig> list) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (ReadmeConfig item : list) {
            Map<String, Object> value = new LinkedHashMap<>();
            value.put("expression", item.getExpression());
            value.put("description", item.getDescription());
            value.put("readmeText", item.getReadmeText());
            value.put("pathMode", item.getPathMode() == null ? null : item.getPathMode().getValue());
            value.put("displayMode", item.getDisplayMode() == null ? null : item.getDisplayMode().getValue());
            value.put("matchMode", item.getMatchMode() == null ? null : item.getMatchMode().getValue());
            value.put("matchTarget", item.getMatchTarget());
            result.add(value);
        }
        return result;
    }

    /**
     * 根据存储源 ID 删除存储源 readme 配置。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @return  删除条数
     */
    @CacheEvict(key = "#storageId")
    public int deleteByStorageId(Integer storageId) {
        int deleteSize = readmeConfigMapper.deleteByStorageId(storageId);
        log.info("删除存储源 ID 为 {} 的目录文档配置 {} 条", storageId, deleteSize);
        return deleteSize;
    }

    /**
     * 复制 readme 配置到新的存储源。
     *
     * @param   newId
     *          新存储源 ID
     *
     * @param   readmeConfigList
     *          原 readme 配置列表
     */
    public void copyToStorageId(Integer newId, List<ReadmeConfig> readmeConfigList) {
        readmeConfigList.forEach(readmeConfig -> {
            ReadmeConfig newReadmeConfig = new ReadmeConfig();
            BeanUtils.copyProperties(readmeConfig, newReadmeConfig);
            newReadmeConfig.setId(null);
            if (newReadmeConfig.getMatchMode() == null) {
                storageRuleMatchModeAssembler.fillLegacyMetadataOnly(newReadmeConfig);
            }
            newReadmeConfig.setStorageId(newId);
            readmeConfigMapper.insert(newReadmeConfig);
        });
    }

}