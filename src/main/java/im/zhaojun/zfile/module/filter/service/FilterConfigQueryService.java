package im.zhaojun.zfile.module.filter.service;

import im.zhaojun.zfile.module.filter.mapper.FilterConfigMapper;
import im.zhaojun.zfile.module.filter.model.entity.FilterConfig;
import jakarta.annotation.Resource;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 存储源过滤规则查询服务，负责缓存查询。
 *
 * @author zhaojun
 */
@Service
@CacheConfig(cacheNames = "filterConfig")
public class FilterConfigQueryService {

    @Resource
    private FilterConfigMapper filterConfigMapper;

    /**
     * 根据存储源 ID 获取存储源配置列表。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @return  存储源过滤规则配置列表
     */
    @Cacheable(key = "'filter-base-' + #storageId",
            condition = "#storageId != null")
    public List<FilterConfig> findByStorageId(Integer storageId) {
        return filterConfigMapper.findByStorageId(storageId);
    }

}