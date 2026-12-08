package im.zhaojun.zfile.module.sso.service;

import im.zhaojun.zfile.module.sso.mapper.SsoConfigMapper;
import im.zhaojun.zfile.module.sso.model.entity.SsoConfig;
import im.zhaojun.zfile.module.sso.model.response.SsoLoginItemResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * SSO 配置查询服务。按 provider 查询的配置写入 {@link #SSO_CONFIG_CACHE_KEY} 缓存，配置变更时由 {@link SsoCommandService} 清除。
 *
 * @author zhaojun
 */
@Service
@RequiredArgsConstructor
@CacheConfig(cacheNames = SsoQueryService.SSO_CONFIG_CACHE_KEY)
public class SsoQueryService {

    public static final String SSO_CONFIG_CACHE_KEY = "ssoConfig";

    private final SsoConfigMapper ssoConfigMapper;

    /**
     * 查询所有 SSO 服务商配置。
     *
     * @return  SSO 服务商配置列表
     */
    public List<SsoConfig> list() {
        return ssoConfigMapper.findAll();
    }

    /**
     * 查询登录页可用的 SSO 服务商。
     *
     * @return  登录页 SSO 服务商列表
     */
    public List<SsoLoginItemResponse> listAllLoginItems() {
        return ssoConfigMapper.findAllLoginItems();
    }

    /**
     * 根据 provider 查询 SSO 配置。
     *
     * @param   provider
     *          SSO 服务商简称
     * @return  SSO 配置，不存在时返回 null
     */
    @Cacheable(key = "#provider", unless = "#result == null", condition = "#provider != null")
    public SsoConfig getProvider(String provider) {
        return ssoConfigMapper.findByProvider(provider);
    }

}