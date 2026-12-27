package im.zhaojun.zfile.module.storage.service;

import cn.hutool.core.convert.Convert;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.storage.cache.ZFileCacheManager;
import im.zhaojun.zfile.core.util.DuplicateKeyUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceMapper;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import jakarta.annotation.Resource;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/**
 * 存储源持久化服务，负责缓存失效与数据库写入。
 *
 * @author zhaojun
 */
@Service
@CacheConfig(cacheNames = "storageSource")
public class StorageSourcePersistenceService {

    @Resource
    private StorageSourceMapper storageSourceMapper;

    @Resource
    private ZFileCacheManager zfileCacheManager;

    @Resource
    private CacheManager cacheManager;

    /**
     * 删除存储源实体并清理缓存。
     *
     * @param   storageSource
     *          存储源实体
     *
     * @return  被删除的存储源
     */
    @Caching(evict = {
            @CacheEvict(key = "#result.id", condition = "#result != null"),
            @CacheEvict(key = "'dto-' + #result.id", condition = "#result != null"),
            @CacheEvict(key = "#result.key", condition = "#result != null")
    })
    public StorageSource deleteStorageSource(StorageSource storageSource) {
        storageSourceMapper.deleteById(storageSource.getId());
        zfileCacheManager.clearUserEnableStorageSourceCache();
        return storageSource;
    }

    @Caching(evict = {
            @CacheEvict(key = "#entity.id"),
            @CacheEvict(key = "#entity.key"),
            @CacheEvict(key = "'dto-' + #entity.id")
    })
    public void updateById(StorageSource entity) {
        storageSourceMapper.updateById(entity);
        zfileCacheManager.clearUserEnableStorageSourceCache();
    }

    /**
     * 保存或修改存储源设置。
     *
     * @param   storageSource
     *          存储源对象
     *
     * @return  保存后对象
     */
    @Caching(evict = {
            @CacheEvict(key = "#result.id", condition = "#result != null"),
            @CacheEvict(key = "'dto-' + #result.id", condition = "#result != null"),
            @CacheEvict(key = "#result.key", condition = "#result != null")
    })
    public StorageSource saveOrUpdate(StorageSource storageSource) {
        try {
            return persist(storageSource);
        } catch (DataAccessException e) {
            String message = e.getMostSpecificCause().getMessage();
            if (DuplicateKeyUtils.isDuplicateKey(e) && message != null && message.contains("mount_path")) {
                throw new BizException(ErrorCode.BIZ_STORAGE_MOUNT_EXISTS, e);
            }
            throw e;
        }
    }

    private StorageSource persist(StorageSource storageSource) {
        if (storageSource.getId() == null) {
            initDefaultOrderNum(storageSource);
            storageSourceMapper.insert(storageSource);
        } else {
            StorageSource originStorageSource = storageSourceMapper.selectById(storageSource.getId());
            if (!StringUtils.equals(originStorageSource.getKey(), storageSource.getKey())) {
                evictStorageKeyCache(originStorageSource.getKey());
            }
            storageSourceMapper.updateById(storageSource);
        }

        if (StringUtils.isEmpty(storageSource.getKey()) && !StringUtils.equals(storageSource.getId().toString(), storageSource.getKey())) {
            storageSource.setKey(Convert.toStr(storageSource.getId()));
            storageSourceMapper.updateById(storageSource);
        }
        zfileCacheManager.clearUserEnableStorageSourceCache();
        return storageSource;
    }

    private void initDefaultOrderNum(StorageSource storageSource) {
        if (storageSource.getOrderNum() != null) {
            return;
        }

        int nextOrderNum = 0;
        for (StorageSource item : storageSourceMapper.findAllOrderByOrderNum()) {
            Integer orderNum = item.getOrderNum();
            if (orderNum != null && orderNum >= nextOrderNum) {
                nextOrderNum = orderNum + 1;
            }
        }
        storageSource.setOrderNum(nextOrderNum);
    }

    private void evictStorageKeyCache(String storageKey) {
        Cache cache = cacheManager.getCache("storageSource");
        if (cache != null) {
            cache.evict(storageKey);
        }
    }

}