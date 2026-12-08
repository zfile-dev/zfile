package im.zhaojun.zfile.core.config.security;

import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.dao.auto.SaTokenDaoBySessionFollowObject;
import cn.dev33.satoken.strategy.SaStrategy;
import cn.dev33.satoken.util.SaFoxUtil;
import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.annotation.RegisterReflection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.Vector;
import java.util.concurrent.TimeUnit;

/**
 * Sa-Token 持久层实现 [ Redis存储、Jackson序列化 ]
 *
 * @author click33
 * @since 1.34.0
 */
// 值序列化器写入默认类型信息，Session 终端列表按实际类型 Vector 记录，反序列化时反射调用其构造器。
@RegisterReflection(classes = Vector.class, memberCategories = MemberCategory.INVOKE_DECLARED_CONSTRUCTORS)
public class SaTokenDaoRedisJackson implements SaTokenDaoBySessionFollowObject {

    /**
     * String 读写专用
     */
    private final StringRedisTemplate stringRedisTemplate;

    /**
     * Object 读写专用
     */
    private final RedisTemplate<String, Object> objectRedisTemplate;

    /**
     * 标记：是否已初始化成功
     */
    private boolean isInit;

    /**
     * 创建 Redis 版 Sa-Token DAO。
     *
     * @param   stringRedisTemplate
     *          字符串值读写模板
     * @param   objectRedisTemplate
     *          对象值读写模板，值序列化器须来自 {@link #createValueSerializer()}
     */
    public SaTokenDaoRedisJackson(StringRedisTemplate stringRedisTemplate,
                                  RedisTemplate<String, Object> objectRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.objectRedisTemplate = objectRedisTemplate;
    }

    /**
     * 基于连接工厂创建字符串模板和使用 Jackson 值序列化器的对象模板。
     *
     * @param   connectionFactory
     *          Redis 连接工厂
     *
     * @return  Redis 版 Sa-Token DAO
     */
    public static SaTokenDaoRedisJackson create(RedisConnectionFactory connectionFactory) {
        StringRedisSerializer keySerializer = new StringRedisSerializer();
        GenericJackson2JsonRedisSerializer valueSerializer = createValueSerializer();

        StringRedisTemplate stringTemplate = new StringRedisTemplate();
        stringTemplate.setConnectionFactory(connectionFactory);
        stringTemplate.afterPropertiesSet();

        RedisTemplate<String, Object> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);
        template.setKeySerializer(keySerializer);
        template.setHashKeySerializer(keySerializer);
        template.setValueSerializer(valueSerializer);
        template.setHashValueSerializer(valueSerializer);
        template.afterPropertiesSet();

        return new SaTokenDaoRedisJackson(stringTemplate, template);
    }

    @Override
    public void init() {
        if(this.isInit) {
            return;
        }

        // 重写 SaSession 生成策略
        SaStrategy.instance.createSession = SaSessionForJacksonCustomized::new;

        // 打上标记，表示已经初始化成功，后续无需再重新初始化
        this.isInit = true;
    }

    static GenericJackson2JsonRedisSerializer createValueSerializer() {
        return GenericJackson2JsonRedisSerializer.builder()
                .objectMapper(SaTokenJacksonSupport.createObjectMapper())
                .defaultTyping(true)
                .build();
    }


    @Override
    public String get(String key) {
        return stringRedisTemplate.opsForValue().get(key);
    }

    @Override
    public void set(String key, String value, long timeout) {
        if(timeout == 0 || timeout <= SaTokenDao.NOT_VALUE_EXPIRE)  {
            return;
        }
        if(timeout == SaTokenDao.NEVER_EXPIRE) {
            stringRedisTemplate.opsForValue().set(key, value);
        } else {
            stringRedisTemplate.opsForValue().set(key, value, timeout, TimeUnit.SECONDS);
        }
    }

    @Override
    public void update(String key, String value) {
        long expire = getTimeout(key);
        // -2 = 无此键
        if(expire == SaTokenDao.NOT_VALUE_EXPIRE) {
            return;
        }
        this.set(key, value, expire);
    }

    @Override
    public void delete(String key) {
        stringRedisTemplate.delete(key);
    }

    @Override
    public long getTimeout(String key) {
        return stringRedisTemplate.getExpire(key);
    }

    @Override
    public void updateTimeout(String key, long timeout) {
        if(timeout == SaTokenDao.NEVER_EXPIRE) {
            // Redis 无法把已有过期时间改为永久，只能重新写入一次
            if(getTimeout(key) != SaTokenDao.NEVER_EXPIRE) {
                this.set(key, this.get(key), timeout);
            }
            return;
        }
        stringRedisTemplate.expire(key, timeout, TimeUnit.SECONDS);
    }

    @Override
    public Object getObject(String key) {
        return objectRedisTemplate.opsForValue().get(key);
    }

    /**
     * 按指定类型获取 Object，不存在时返回 null（Sa-Token 1.41 起新增的抽象方法）。
     *
     * @param   key
     *          缓存 key
     * @param   classType
     *          期望的对象类型
     * @return  反序列化后的对象，找不到则返回 null
     */
    @Override
    public <T> T getObject(String key, Class<T> classType) {
        return SaTokenJacksonSupport.castOrNull(getObject(key), classType);
    }

    @Override
    public void setObject(String key, Object object, long timeout) {
        if(timeout == 0 || timeout <= SaTokenDao.NOT_VALUE_EXPIRE)  {
            return;
        }
        if(timeout == SaTokenDao.NEVER_EXPIRE) {
            objectRedisTemplate.opsForValue().set(key, object);
        } else {
            objectRedisTemplate.opsForValue().set(key, object, timeout, TimeUnit.SECONDS);
        }
    }

    @Override
    public void updateObject(String key, Object object) {
        long expire = getObjectTimeout(key);
        // -2 = 无此键
        if(expire == SaTokenDao.NOT_VALUE_EXPIRE) {
            return;
        }
        this.setObject(key, object, expire);
    }

    @Override
    public void deleteObject(String key) {
        objectRedisTemplate.delete(key);
    }

    @Override
    public long getObjectTimeout(String key) {
        return objectRedisTemplate.getExpire(key);
    }

    @Override
    public void updateObjectTimeout(String key, long timeout) {
        if(timeout == SaTokenDao.NEVER_EXPIRE) {
            // Redis 无法把已有过期时间改为永久，只能重新写入一次
            if (getObjectTimeout(key) != SaTokenDao.NEVER_EXPIRE) {
                this.setObject(key, this.getObject(key), timeout);
            }
            return;
        }
        objectRedisTemplate.expire(key, timeout, TimeUnit.SECONDS);
    }


    @Override
    public List<String> searchData(String prefix, String keyword, int start, int size, boolean sortType) {
        Set<String> keys = stringRedisTemplate.keys(prefix + "*" + keyword + "*");
        List<String> list = new ArrayList<>(keys);
        return SaFoxUtil.searchList(list, start, size, sortType);
    }

}