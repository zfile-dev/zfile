package im.zhaojun.zfile.module.config.service;

import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import jakarta.annotation.Resource;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

/**
 * 系统配置查询服务，负责缓存读取。
 *
 * @author zhaojun
 */
@Service
@CacheConfig(cacheNames = SystemConfigService.CACHE_NAME)
public class SystemConfigQueryService {

    /**
     * 系统配置 DTO 在 {@link SystemConfigService#CACHE_NAME} 缓存中的 key，直接写缓存时须使用同一 key.
     */
    public static final String CACHE_KEY = "dto";

    @Resource
    private SystemConfigLoader systemConfigLoader;

    /**
     * 获取系统配置，优先从缓存读取。
     *
     * @return  系统配置 DTO
     */
    @Cacheable(key = "'" + CACHE_KEY + "'")
    public SystemConfigDTO getSystemConfig() {
        return systemConfigLoader.loadSystemConfig();
    }

}