package im.zhaojun.zfile.module.link.cache;

import cn.hutool.cache.impl.CacheObj;
import cn.hutool.cache.impl.TimedCache;
import im.zhaojun.zfile.module.link.model.dto.CacheInfo;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 直链/短链访问频率限制缓存
 */
@Service
public class LinkRateLimiterCache {

    /**
     * 缓存条目默认存活时间，单位毫秒。
     */
    private static final Integer DEFAULT_TIME_OUT = 60_000;

    private final TimedCache<String, AtomicInteger> timedCache = new TimedCache<>(DEFAULT_TIME_OUT);

    public AtomicInteger get(String key, boolean isUpdateLastAccess) {
        return timedCache.get(key, isUpdateLastAccess);
    }

    public void put(String key, AtomicInteger object, long timeout) {
        timedCache.put(key, object, timeout);
    }

    public List<CacheInfo<String, Integer>> getCacheInfo() {
        List<CacheInfo<String, Integer>> cacheInfoList = new ArrayList<>();

        Iterator<CacheObj<String, AtomicInteger>> cacheObjIterator = timedCache.cacheObjIterator();
        while (cacheObjIterator.hasNext()) {
            CacheObj<String, AtomicInteger> next = cacheObjIterator.next();
            CacheInfo<String, Integer> cacheInfo = new CacheInfo<>();
            cacheInfo.setKey(next.getKey());
            cacheInfo.setValue(next.getValue().get());
            cacheInfo.setTtl(next.getTtl());
            cacheInfo.setExpiredTime(next.getExpiredTime());
            cacheInfoList.add(cacheInfo);
        }

        cacheInfoList.sort(Comparator.comparingInt(CacheInfo<String, Integer>::getValue).reversed()
                .thenComparing(CacheInfo::getKey));
        return cacheInfoList;
    }

}