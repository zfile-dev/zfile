package im.zhaojun.zfile.module.storage.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import im.zhaojun.zfile.module.storage.mapper.NetworkProxyMapper;
import im.zhaojun.zfile.module.storage.model.entity.NetworkProxy;
import jakarta.annotation.Resource;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 网络出站代理查询服务, 只负责读取与缓存查询。
 *
 * @author zhaojun
 */
@Service
@CacheConfig(cacheNames = "networkProxy")
public class NetworkProxyQueryService {

    @Resource
    private NetworkProxyMapper networkProxyMapper;

    /**
     * 查询所有代理, 按 ID 升序。
     *
     * @return  代理列表
     */
    public List<NetworkProxy> listAll() {
        return networkProxyMapper.selectList(
                Wrappers.<NetworkProxy>lambdaQuery().orderByAsc(NetworkProxy::getId));
    }

    /**
     * 根据 ID 查询代理(走缓存)。
     *
     * @param   id
     *          代理 ID
     *
     * @return  代理实体, 不存在时返回 null
     */
    @Cacheable(key = "#id", unless = "#result == null", condition = "#id != null")
    public NetworkProxy findById(Integer id) {
        if (id == null) {
            return null;
        }
        return networkProxyMapper.selectById(id);
    }

}