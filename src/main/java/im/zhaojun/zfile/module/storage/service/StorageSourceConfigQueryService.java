package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.module.storage.mapper.StorageSourceConfigMapper;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import jakarta.annotation.Resource;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.CachePut;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 存储源参数查询服务，负责缓存查询。
 *
 * @author zhaojun
 */
@Service
@CacheConfig(cacheNames = "storageSourceConfig")
public class StorageSourceConfigQueryService {

    @Resource
    private StorageSourceConfigMapper storageSourceConfigMapper;

    /**
     * 根据存储源 ID 查询存储源拓展配置，并按照存储源 id 排序。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @return  存储源拓展配置列表
     */
    @Cacheable(key = "#storageId", unless = "#result == null or #result.size() == 0", condition = "#storageId != null ")
    public List<StorageSourceConfig> selectStorageConfigByStorageId(Integer storageId) {
        return storageSourceConfigMapper.findByStorageIdOrderById(storageId);
    }

    @CachePut(key = "#storageId")
    public List<StorageSourceConfig> reloadStorageConfig(Integer storageId) {
        return storageSourceConfigMapper.findByStorageIdOrderById(storageId);
    }

}