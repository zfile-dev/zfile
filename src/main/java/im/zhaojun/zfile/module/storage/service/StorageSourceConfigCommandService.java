package im.zhaojun.zfile.module.storage.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceConfigMapper;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * 存储源参数命令服务，负责写入与缓存失效。
 *
 * @author zhaojun
 */
@Slf4j
@Service
@CacheConfig(cacheNames = "storageSourceConfig")
public class StorageSourceConfigCommandService {

    @Resource
    private StorageSourceConfigMapper storageSourceConfigMapper;

    /**
     * 根据存储源 ID 删除所有设置。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @return  删除条数
     */
    @CacheEvict(key = "#storageId")
    public int deleteByStorageId(Integer storageId) {
        int deleteSize = storageSourceConfigMapper.deleteByStorageId(storageId);
        log.info("删除存储源 ID 为 {} 的参数配置 {} 条", storageId, deleteSize);
        return deleteSize;
    }

    /**
     * 批量保存参数配置。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   configList
     *          参数配置集合
     */
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(key = "#storageId", beforeInvocation = true)
    public void saveBatch(Integer storageId, Collection<StorageSourceConfig> configList) {
        int deleteSize = storageSourceConfigMapper.deleteByStorageId(storageId);
        log.info("批量保存存储源 ID 为 {} 的参数配置完成，原有 {} 条，本次保存 {} 条",
                storageId, deleteSize, configList.size());

        configList.forEach(storageSourceConfig -> {
            storageSourceConfig.setStorageId(storageId);
            storageSourceConfigMapper.insert(storageSourceConfig);

            if (log.isDebugEnabled()) {
                log.debug("新增存储源参数配置, 存储源 ID: {}, 存储源类型: {}, 参数名: {}",
                        storageSourceConfig.getStorageId(), storageSourceConfig.getType().getDescription(),
                        storageSourceConfig.getName());
            }
        });
    }

    /**
     * 批量更新存储源设置。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   storageSourceConfigList
     *          存储源设置列表
     */
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(key = "#storageId")
    public void updateBatch(Integer storageId, List<StorageSourceConfig> storageSourceConfigList) {
        storageSourceConfigList.forEach(storageSourceConfig -> {
            var target = Wrappers.<StorageSourceConfig>lambdaUpdate()
                    .eq(StorageSourceConfig::getStorageId, storageId)
                    .eq(StorageSourceConfig::getId, storageSourceConfig.getId())
                    .eq(StorageSourceConfig::getName, storageSourceConfig.getName());
            int updated = storageSourceConfigMapper.update(target.set(StorageSourceConfig::getValue, storageSourceConfig.getValue()));
            // 部分数据库把同值更新计为零行，只有目标值未落库时才回滚。
            if (updated == 0) {
                StorageSourceConfig stored = storageSourceConfigMapper.selectById(storageSourceConfig.getId());
                if (stored == null || !Objects.equals(stored.getStorageId(), storageId)
                        || !Objects.equals(stored.getName(), storageSourceConfig.getName())
                        || !Objects.equals(stored.getValue(), storageSourceConfig.getValue())) {
                    throw new BizException(ErrorCode.BIZ_CONFLICT, "存储源配置已变更，请重新读取后再保存");
                }
            }

            if (log.isDebugEnabled()) {
                log.debug("更新存储源参数配置, 存储源 ID: {}, 参数名: {}", storageId, storageSourceConfig.getName());
            }
        });
    }

    /**
     * 写入存储源的单个参数，已有该参数时更新值，没有时新增。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @param   type
     *          存储源类型
     *
     * @param   name
     *          参数名
     *
     * @param   title
     *          参数显示名称，新增时写入
     *
     * @param   value
     *          参数值
     */
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(key = "#storageId")
    public void saveValue(Integer storageId, StorageTypeEnum type, String name, String title, String value) {
        if (storageSourceConfigMapper.updateValueByStorageIdAndName(storageId, name, value) > 0) {
            return;
        }
        StorageSourceConfig storageSourceConfig = new StorageSourceConfig();
        storageSourceConfig.setStorageId(storageId);
        storageSourceConfig.setType(type);
        storageSourceConfig.setName(name);
        storageSourceConfig.setTitle(title);
        storageSourceConfig.setValue(value);
        storageSourceConfigMapper.insert(storageSourceConfig);
    }

    /**
     * 复制参数配置到新的存储源。
     *
     * @param   newId
     *          新存储源 ID
     *
     * @param   storageSourceConfigList
     *          原参数配置列表
     */
    public void copyToStorageId(Integer newId, List<StorageSourceConfig> storageSourceConfigList) {
        storageSourceConfigList.forEach(storageSourceConfig -> {
            StorageSourceConfig newStorageSourceConfig = new StorageSourceConfig();
            BeanUtils.copyProperties(storageSourceConfig, newStorageSourceConfig);
            newStorageSourceConfig.setId(null);
            newStorageSourceConfig.setStorageId(newId);
            storageSourceConfigMapper.insert(newStorageSourceConfig);
        });
    }

}