package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.module.user.mapper.UserStorageSourceMapper;
import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import jakarta.annotation.Resource;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import static im.zhaojun.zfile.module.user.service.UserStorageSourceService.USER_STORAGE_SOURCE_CACHE_KEY;

/**
 * 用户存储源权限查询服务，负责可缓存的只读查询。
 *
 * @author zhaojun
 */
@Service
@CacheConfig(cacheNames = USER_STORAGE_SOURCE_CACHE_KEY)
public class UserStorageSourceQueryService {

    @Resource
    private UserStorageSourceMapper userStorageSourceMapper;

    /**
     * 根据用户 ID 和存储策略 ID 查询存储策略权限。
     *
     * @param   userId
     *          用户 ID
     * @param   storageId
     *          存储策略 ID
     * @return  存储策略权限
     */
    @Cacheable(key = "#userId + '-' + #storageId",
            unless = "#result == null",
            condition = "#userId != null && #storageId != null")
    public UserStorageSource getByUserIdAndStorageId(Integer userId, Integer storageId) {
        return userStorageSourceMapper.getByUserIdAndStorageId(userId, storageId);
    }

    /**
     * 判断指定存储源是否存在用户级代理下载限速配置。
     *
     * @param   storageId
     *          存储源 ID
     * @return  是否存在用户级代理下载限速配置
     */
    @Cacheable(key = "'proxy-limit-configured-' + #storageId",
            condition = "#storageId != null")
    public boolean existsCustomProxyLimitSpeedByStorageId(Integer storageId) {
        return userStorageSourceMapper.countCustomProxyLimitSpeedByStorageId(storageId) > 0;
    }

}