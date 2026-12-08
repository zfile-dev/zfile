package im.zhaojun.zfile.module.readme.service;

import im.zhaojun.zfile.module.readme.mapper.ReadmeConfigMapper;
import im.zhaojun.zfile.module.readme.model.entity.ReadmeConfig;
import jakarta.annotation.Resource;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 存储源 readme 配置查询服务，负责缓存查询。
 *
 * @author zhaojun
 */
@Service
@CacheConfig(cacheNames = "readmeConfig")
public class ReadmeConfigQueryService {

    @Resource
    private ReadmeConfigMapper readmeConfigMapper;

    /**
     * 根据存储源 ID 查询文档配置。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @return  存储源文档配置列表
     */
    @Cacheable(key = "#storageId",
            condition = "#storageId != null")
    public List<ReadmeConfig> findByStorageId(Integer storageId) {
        return readmeConfigMapper.findByStorageId(storageId);
    }

}