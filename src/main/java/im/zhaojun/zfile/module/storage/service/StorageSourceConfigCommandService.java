package im.zhaojun.zfile.module.storage.service;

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
            storageSourceConfig.setStorageId(storageId);
            storageSourceConfigMapper.updateById(storageSourceConfig);

            if (log.isDebugEnabled()) {
                log.debug("更新存储源参数配置, 存储源 ID: {}, 存储源类型: {}, 参数名: {}",
                        storageSourceConfig.getStorageId(), storageSourceConfig.getType().getDescription(),
                        storageSourceConfig.getName());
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