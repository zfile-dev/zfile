package im.zhaojun.zfile.module.filter.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.filter.mapper.FilterConfigMapper;
import im.zhaojun.zfile.module.filter.model.entity.FilterConfig;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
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
 * 存储源过滤规则命令服务，负责写入与缓存失效。
 *
 * @author zhaojun
 */
@Slf4j
@Service
@CacheConfig(cacheNames = "filterConfig")
public class FilterConfigCommandService {

    @Resource
    private FilterConfigMapper filterConfigMapper;

    @Resource
    private StorageRuleMatchModeAssembler storageRuleMatchModeAssembler;

    @Resource
    private AuditLogService auditLogService;

    /**
     * 全量替换存储源过滤规则配置：同一事务内先删除原有配置，再插入新配置。
     * 表达式在写入前全部校验，任一条不合法则整批不保存。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   filterConfigList
     *          存储源过滤规则配置列表
     *
     * @throws  BizException
     *          规则表达式不合法，错误码 {@link ErrorCode#BIZ_BAD_REQUEST}
     */
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(key = "'filter-base-' + #storageId")
    public void batchSave(Integer storageId, List<FilterConfig> filterConfigList) {
        filterConfigList.forEach(storageRuleMatchModeAssembler::fillForPersist);
        StorageRuleMatcher.validateExpressions(filterConfigList, "过滤规则");

        List<FilterConfig> before = filterConfigMapper.findByStorageId(storageId);
        int deleteSize = filterConfigMapper.deleteByStorageId(storageId);
        log.info("批量保存存储源 ID 为 {} 的过滤规则完成，原有 {} 条，本次保存 {} 条",
                storageId, deleteSize, filterConfigList.size());

        for (FilterConfig filterConfig : filterConfigList) {
            filterConfig.setId(null);
            filterConfig.setStorageId(storageId);
            filterConfigMapper.insert(filterConfig);

            if (log.isDebugEnabled()) {
                log.debug("新增过滤规则, 存储源 ID: {}, 表达式: {}, 描述: {}, 隐藏模式: {}",
                        filterConfig.getStorageId(), filterConfig.getExpression(),
                        filterConfig.getDescription(), filterConfig.getMode().getValue());
            }
        }

        auditLogService.success(AuditLogActionEnum.STORAGE_FILTER_UPDATE, "STORAGE", storageId,
                null, "更新存储源过滤规则，共 " + filterConfigList.size() + " 条",
                AuditValueFormatter.buildChangeDetail("rules", snapshot(before), snapshot(filterConfigList)));
    }

    private List<Map<String, Object>> snapshot(List<FilterConfig> list) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (FilterConfig item : list) {
            Map<String, Object> value = new LinkedHashMap<>();
            value.put("expression", item.getExpression());
            value.put("description", item.getDescription());
            value.put("mode", item.getMode() == null ? null : item.getMode().getValue());
            value.put("matchMode", item.getMatchMode() == null ? null : item.getMatchMode().getValue());
            value.put("matchTarget", item.getMatchTarget());
            result.add(value);
        }
        return result;
    }

    /**
     * 根据存储源 ID 删除所有过滤规则配置。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @return  删除条数
     */
    @CacheEvict(key = "'filter-base-' + #storageId")
    public int deleteByStorageId(Integer storageId) {
        int deleteSize = filterConfigMapper.deleteByStorageId(storageId);
        log.info("删除存储源 ID 为 {} 的过滤规则 {} 条", storageId, deleteSize);
        return deleteSize;
    }

    /**
     * 复制过滤规则到新的存储源。
     *
     * @param   newId
     *          新存储源 ID
     *
     * @param   filterConfigList
     *          原过滤规则列表
     */
    public void copyToStorageId(Integer newId, List<FilterConfig> filterConfigList) {
        filterConfigList.forEach(filterConfig -> {
            FilterConfig newFilterConfig = new FilterConfig();
            BeanUtils.copyProperties(filterConfig, newFilterConfig);
            newFilterConfig.setId(null);
            if (newFilterConfig.getMatchMode() == null) {
                storageRuleMatchModeAssembler.fillLegacyMetadataOnly(newFilterConfig);
            }
            newFilterConfig.setStorageId(newId);
            filterConfigMapper.insert(newFilterConfig);
        });
    }

}