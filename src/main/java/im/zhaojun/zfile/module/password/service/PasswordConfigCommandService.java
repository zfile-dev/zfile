package im.zhaojun.zfile.module.password.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import im.zhaojun.zfile.module.password.mapper.PasswordConfigMapper;
import im.zhaojun.zfile.module.password.model.entity.PasswordConfig;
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
 * 存储源密码配置命令服务，负责写入与缓存失效。
 *
 * @author zhaojun
 */
@Slf4j
@Service
@CacheConfig(cacheNames = "passwordConfig")
public class PasswordConfigCommandService {

    @Resource
    private PasswordConfigMapper passwordConfigMapper;

    @Resource
    private PasswordRuleAssembler passwordRuleAssembler;

    @Resource
    private AuditLogService auditLogService;

    /**
     * 批量保存指定存储源 ID 的密码规则列表。
     * 表达式在写入前全部校验，任一条不合法则整批不保存。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   passwordConfigList
     *          密码规则列表
     *
     * @throws  BizException
     *          规则表达式不合法，错误码 {@link ErrorCode#BIZ_BAD_REQUEST}
     */
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(key = "#storageId")
    public void batchSave(Integer storageId, List<PasswordConfig> passwordConfigList) {
        validateRules(passwordConfigList);
        passwordConfigMapper.lockStorage(storageId);
        replace(storageId, passwordConfigList, passwordConfigMapper.findByStorageId(storageId));
    }

    /** ID 仅对当前规则集有效，替换后数据库会为所有行分配新 ID。 */
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(key = "#storageId")
    public List<PasswordConfig> replacePreservingPasswords(Integer storageId, List<PasswordConfig> rules) {
        if (passwordConfigMapper.lockStorage(storageId) == null) {
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_FOUND);
        }
        var before = passwordConfigMapper.findByStorageId(storageId);
        Map<Integer, PasswordConfig> remaining = new LinkedHashMap<>();
        before.forEach(rule -> remaining.put(rule.getId(), rule));
        for (var rule : rules) {
            if (rule.getStorageId() != null && !storageId.equals(rule.getStorageId())) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "规则所属存储源不匹配");
            }
            if (rule.getId() != null) {
                var previous = remaining.remove(rule.getId());
                if (previous == null) {
                    throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "规则 ID 已失效、重复或不属于当前存储源");
                }
                if (rule.getPassword() == null) {
                    rule.setPassword(previous.getPassword());
                }
            } else if (rule.getPassword() == null) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "新规则缺少目录密码");
            }
        }
        validateRules(rules);
        replace(storageId, rules, before);
        return rules;
    }

    private void validateRules(List<PasswordConfig> passwordConfigList) {
        passwordConfigList.forEach(passwordRuleAssembler::fillForPersist);
        StorageRuleMatcher.validateExpressions(passwordConfigList, "密码规则");

    }

    private void replace(Integer storageId, List<PasswordConfig> passwordConfigList, List<PasswordConfig> before) {
        int deleteSize = passwordConfigMapper.deleteByStorageId(storageId);
        log.info("批量保存存储源 ID 为 {} 的密码规则完成，原有 {} 条，本次保存 {} 条",
                storageId, deleteSize, passwordConfigList.size());

        passwordConfigList.forEach(passwordConfig -> {
            passwordConfig.setId(null);
            passwordConfig.setStorageId(storageId);
            passwordConfigMapper.insert(passwordConfig);

            if (log.isDebugEnabled()) {
                log.debug("新增密码规则, 存储源 ID: {}, 表达式: {}, 描述: {}",
                        passwordConfig.getStorageId(), passwordConfig.getExpression(),
                        passwordConfig.getDescription());
            }
        });

        auditLogService.success(AuditLogActionEnum.STORAGE_PASSWORD_UPDATE, "STORAGE", storageId,
                null, "更新存储源文件夹密码规则，共 " + passwordConfigList.size() + " 条",
                AuditValueFormatter.buildChangeDetail("rules", snapshot(before), snapshot(passwordConfigList)));
    }

    private List<Map<String, Object>> snapshot(List<PasswordConfig> list) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (PasswordConfig item : list) {
            Map<String, Object> value = new LinkedHashMap<>();
            value.put("expression", item.getExpression());
            value.put("description", item.getDescription());
            value.put("password", item.getPassword() == null ? null : "***");
            value.put("matchMode", item.getMatchMode() == null ? null : item.getMatchMode().getValue());
            value.put("matchTarget", item.getMatchTarget());
            result.add(value);
        }
        return result;
    }

    /**
     * 根据存储源 ID 删除所有密码规则。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @return  删除条数
     */
    @CacheEvict(key = "#storageId")
    public int deleteByStorageId(Integer storageId) {
        int deleteSize = passwordConfigMapper.deleteByStorageId(storageId);
        log.info("删除存储源 ID 为 {} 的密码规则 {} 条", storageId, deleteSize);
        return deleteSize;
    }

    /**
     * 复制密码规则到新的存储源。
     *
     * @param   newId
     *          新存储源 ID
     *
     * @param   passwordConfigList
     *          原密码规则列表
     */
    public void copyToStorageId(Integer newId, List<PasswordConfig> passwordConfigList) {
        passwordConfigList.forEach(passwordConfig -> {
            PasswordConfig newPasswordConfig = new PasswordConfig();
            BeanUtils.copyProperties(passwordConfig, newPasswordConfig);
            newPasswordConfig.setId(null);
            if (newPasswordConfig.getMatchMode() == null) {
                passwordRuleAssembler.fillLegacyMetadataOnly(newPasswordConfig);
            }
            newPasswordConfig.setStorageId(newId);
            passwordConfigMapper.insert(newPasswordConfig);
        });
    }

}