package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import jakarta.annotation.Resource;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

/**
 * 用户查询服务，负责缓存查询。
 *
 * @author zhaojun
 */
@Service
@CacheConfig(cacheNames = UserService.USER_CACHE_KEY)
public class UserQueryService {

    @Resource
    private UserMapper userMapper;

    /**
     * 根据用户 ID 获取用户。
     *
     * @param   id
     *          用户 ID
     *
     * @return  用户
     */
    @Cacheable(key = "#id", unless = "#result == null", condition = "#id != null")
    public User getById(Integer id) {
        return userMapper.selectById(id);
    }

    /**
     * 根据用户名获取用户 ID。
     *
     * @param   username
     *          用户名
     *
     * @return  用户 ID
     */
    @Cacheable(key = "#username", unless = "#result == null", condition = "#username != null")
    public Integer getIdByUsername(String username) {
        return userMapper.findIdByUsername(username);
    }

}