package im.zhaojun.zfile.module.link.service;

import im.zhaojun.zfile.module.link.mapper.ShortLinkMapper;
import im.zhaojun.zfile.module.link.model.entity.ShortLink;
import jakarta.annotation.Resource;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

/**
 * 短链查询服务，负责缓存查询。
 *
 * @author zhaojun
 */
@Service
@CacheConfig(cacheNames = "shortLink")
public class ShortLinkQueryService {

    @Resource
    private ShortLinkMapper shortLinkMapper;

    /**
     * 根据短链接 key 查询短链接。
     *
     * @param   key
     *          短链接 key
     *
     * @return  短链接信息
     */
    @Cacheable(key = "#key", unless = "#result == null", condition = "#key != null")
    public ShortLink findByKey(String key) {
        return shortLinkMapper.findByKey(key);
    }

}