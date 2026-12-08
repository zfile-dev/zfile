package im.zhaojun.zfile.core.config.security;

import cn.hutool.cache.CacheUtil;
import cn.hutool.cache.impl.TimedCache;
import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.dao.auto.SaTokenDaoBySessionFollowObject;
import cn.dev33.satoken.strategy.SaStrategy;
import cn.dev33.satoken.util.SaFoxUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import im.zhaojun.zfile.core.config.security.mapper.SaTokenDataMapper;
import im.zhaojun.zfile.core.config.security.model.SaTokenData;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.aot.hint.annotation.RegisterReflectionForBinding;
import org.springframework.dao.DuplicateKeyException;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Sa-Token 持久层实现 [ 数据库存储、Jackson 序列化 ]。
 *
 * @author zhaojun
 */
@Slf4j
@RequiredArgsConstructor
public class SaTokenDaoDatabaseJackson implements SaTokenDaoBySessionFollowObject {

    private static final long LOCAL_CACHE_TIMEOUT_MS = 60_000L;

    private static final String VALUE_TYPE_STRING = "STRING";

    private static final String VALUE_TYPE_OBJECT = "OBJECT";

    private final SaTokenDataMapper saTokenDataMapper;

    private final TimedCache<String, SaTokenData> localCache = CacheUtil.newTimedCache(LOCAL_CACHE_TIMEOUT_MS);

    private ObjectMapper objectMapper;

    @Override
    public void init() {
        this.objectMapper = SaTokenJacksonSupport.createObjectMapper();
        this.localCache.schedulePrune(LOCAL_CACHE_TIMEOUT_MS);
        SaStrategy.instance.createSession = SaSessionForJacksonCustomized::new;
    }

    @Override
    public String get(String key) {
        SaTokenData data = getValidData(key);
        if (data == null || !VALUE_TYPE_STRING.equals(data.getValueType())) {
            return null;
        }
        return data.getValueText();
    }

    @Override
    public void set(String key, String value, long timeout) {
        save(key, value, VALUE_TYPE_STRING, timeout);
    }

    @Override
    public void update(String key, String value) {
        long expire = getTimeout(key);
        if (expire == SaTokenDao.NOT_VALUE_EXPIRE) {
            return;
        }
        set(key, value, expire);
    }

    @Override
    public void delete(String key) {
        deleteDatabaseData(key);
    }

    @Override
    public long getTimeout(String key) {
        return getTimeoutByKey(key);
    }

    @Override
    public void updateTimeout(String key, long timeout) {
        updateTimeoutByKey(key, timeout);
    }

    @Override
    public Object getObject(String key) {
        SaTokenData data = getValidData(key);
        if (data == null || !VALUE_TYPE_OBJECT.equals(data.getValueType())) {
            return null;
        }
        return deserializeObject(data.getValueText());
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
        save(key, serializeObject(object), VALUE_TYPE_OBJECT, timeout);
    }

    @Override
    public void updateObject(String key, Object object) {
        long expire = getObjectTimeout(key);
        if (expire == SaTokenDao.NOT_VALUE_EXPIRE) {
            return;
        }
        setObject(key, object, expire);
    }

    @Override
    public void deleteObject(String key) {
        deleteDatabaseData(key);
    }

    @Override
    public long getObjectTimeout(String key) {
        return getTimeoutByKey(key);
    }

    @Override
    public void updateObjectTimeout(String key, long timeout) {
        updateTimeoutByKey(key, timeout);
    }

    @Override
    public List<String> searchData(String prefix, String keyword, int start, int size, boolean sortType) {
        QueryWrapper<SaTokenData> wrapper = new QueryWrapper<SaTokenData>()
                .select("key_name", "expire_time")
                .likeRight("key_name", prefix);
        if (keyword != null && !keyword.isEmpty()) {
            wrapper.like("key_name", keyword);
        }
        List<String> keys = new ArrayList<>(saTokenDataMapper.selectList(wrapper)
                .stream()
                .filter(this::isValidOrDelete)
                .map(SaTokenData::getKeyName)
                .toList());
        return SaFoxUtil.searchList(keys, start, size, sortType);
    }

    /**
     * 清理已过期的 Sa-Token 数据。
     */
    public void cleanExpiredData() {
        int count = saTokenDataMapper.deleteExpired(System.currentTimeMillis());
        if (count > 0) {
            log.info("已清理过期 Sa-Token 数据 {} 条", count);
        }
    }

    @Override
    public void destroy() {
        localCache.cancelPruneSchedule();
        localCache.clear();
    }

    private void save(String key, String value, String valueType, long timeout) {
        if (timeout == 0 || timeout <= SaTokenDao.NOT_VALUE_EXPIRE) {
            return;
        }
        SaTokenData existData = saTokenDataMapper.selectById(key);
        SaTokenData data = new SaTokenData();
        Date now = new Date();
        data.setKeyName(key);
        data.setValueText(value);
        data.setValueType(valueType);
        data.setExpireTime(toExpireTime(timeout));
        data.setUpdateTime(now);

        if (existData == null) {
            data.setCreateTime(now);
            try {
                saTokenDataMapper.insert(data);
            } catch (DuplicateKeyException e) {
                data.setUpdateTime(new Date());
                saTokenDataMapper.updateById(data);
            }
        } else {
            saTokenDataMapper.updateById(data);
        }
        putLocalCache(data);
    }

    private SaTokenData getValidData(String key) {
        SaTokenData data = localCache.get(key, false);
        if (data != null) {
            if (isValid(data)) {
                return data;
            }
            deleteDatabaseData(key);
            return null;
        }

        data = saTokenDataMapper.selectById(key);
        if (data == null) {
            return null;
        }
        if (!isValid(data)) {
            deleteDatabaseData(key);
            return null;
        }
        putLocalCache(data);
        return data;
    }

    private boolean isValidOrDelete(SaTokenData data) {
        if (isValid(data)) {
            return true;
        }
        deleteDatabaseData(data.getKeyName());
        return false;
    }

    private boolean isValid(SaTokenData data) {
        Long expireTime = data.getExpireTime();
        return expireTime != null
                && (expireTime == SaTokenDao.NEVER_EXPIRE || expireTime > System.currentTimeMillis());
    }

    private long getTimeoutByKey(String key) {
        SaTokenData data = getValidData(key);
        if (data == null) {
            return SaTokenDao.NOT_VALUE_EXPIRE;
        }
        Long expireTime = data.getExpireTime();
        if (expireTime == null) {
            deleteDatabaseData(key);
            return SaTokenDao.NOT_VALUE_EXPIRE;
        }
        if (expireTime == SaTokenDao.NEVER_EXPIRE) {
            return SaTokenDao.NEVER_EXPIRE;
        }
        if (expireTime <= System.currentTimeMillis()) {
            deleteDatabaseData(key);
            return SaTokenDao.NOT_VALUE_EXPIRE;
        }
        return remainingSeconds(expireTime);
    }

    private void updateTimeoutByKey(String key, long timeout) {
        SaTokenData data = getValidData(key);
        if (data == null) {
            return;
        }
        if (timeout <= 0 && timeout != SaTokenDao.NEVER_EXPIRE) {
            deleteDatabaseData(key);
            return;
        }
        data.setExpireTime(toExpireTime(timeout));
        data.setUpdateTime(new Date());
        saTokenDataMapper.updateById(data);
        putLocalCache(data);
    }

    private long toExpireTime(long timeout) {
        if (timeout == SaTokenDao.NEVER_EXPIRE) {
            return SaTokenDao.NEVER_EXPIRE;
        }
        return System.currentTimeMillis() + timeout * 1000;
    }

    private String serializeObject(Object object) {
        if (object == null) {
            return null;
        }
        try {
            StoredObject storedObject = new StoredObject();
            storedObject.setClassName(object.getClass().getName());
            storedObject.setValueJson(objectMapper.writeValueAsString(object));
            return objectMapper.writeValueAsString(storedObject);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Sa-Token 对象序列化失败", e);
        }
    }

    private Object deserializeObject(String value) {
        if (value == null) {
            return null;
        }
        try {
            StoredObject storedObject = objectMapper.readValue(value, StoredObject.class);
            Class<?> clazz = Class.forName(storedObject.getClassName());
            return objectMapper.readValue(storedObject.getValueJson(), clazz);
        } catch (JsonProcessingException | ClassNotFoundException e) {
            throw new IllegalStateException("Sa-Token 对象反序列化失败", e);
        }
    }

    /**
     * 剩余不足 1 秒时按 1 秒返回，避免调用方把即将过期的数据当作已不存在。
     */
    private static long remainingSeconds(long expireTime) {
        return Math.max(1, (long) Math.ceil((expireTime - System.currentTimeMillis()) / 1000.0));
    }

    private void putLocalCache(SaTokenData data) {
        long timeout = getLocalCacheTimeout(data);
        if (timeout <= 0) {
            return;
        }
        localCache.put(data.getKeyName(), data, timeout);
    }

    private long getLocalCacheTimeout(SaTokenData data) {
        Long expireTime = data.getExpireTime();
        if (expireTime == null) {
            return 0;
        }
        if (expireTime == SaTokenDao.NEVER_EXPIRE) {
            return LOCAL_CACHE_TIMEOUT_MS;
        }
        return Math.min(LOCAL_CACHE_TIMEOUT_MS, expireTime - System.currentTimeMillis());
    }

    private void deleteDatabaseData(String key) {
        localCache.remove(key);
        saTokenDataMapper.deleteById(key);
    }

    @Data
    @RegisterReflectionForBinding
    private static class StoredObject {

        private String className;

        private String valueJson;

    }

}