package im.zhaojun.zfile.module.share.service;

import im.zhaojun.zfile.module.share.mapper.ShareLinkMapper;
import im.zhaojun.zfile.module.share.model.entity.ShareLink;
import jakarta.annotation.Resource;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

/**
 * 分享链接查询服务，负责缓存查询。
 *
 * @author zhaojun
 */
@Service
@CacheConfig(cacheNames = "shareLink")
public class ShareLinkQueryService {

    @Resource
    private ShareLinkMapper shareLinkMapper;

    /**
     * 获取指定分享链接。缓存键中的版本号在分享表结构或存量分享数据迁移后递增，Redis 中按旧结构序列化的分享不再被读取。
     *
     * @param   shareKey
     *          分享 key
     *
     * @return  分享链接
     */
    @Cacheable(key = "'shareKey:v2:' + #shareKey", condition = "#shareKey != null", unless = "#result == null")
    public ShareLink getByShareKey(String shareKey) {
        return shareLinkMapper.getByShareKey(shareKey);
    }

}