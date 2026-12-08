package im.zhaojun.zfile.module.link.cache;

import im.zhaojun.zfile.module.link.model.dto.CacheInfo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LinkRateLimiterCacheTest {

    @Test
    @DisplayName("统计快照按次数降序，同次数按客户端 IP 文本升序")
    void ordersSnapshotByCountThenIp() {
        LinkRateLimiterCache cache = new LinkRateLimiterCache();
        AtomicInteger counter = new AtomicInteger(3);
        cache.put("10.0.0.3", new AtomicInteger(1), 60_000);
        cache.put("10.0.0.2", counter, 60_000);
        cache.put("10.0.0.1", new AtomicInteger(1), 60_000);

        var rows = cache.getCacheInfo();
        counter.incrementAndGet();

        assertEquals(List.of("10.0.0.2", "10.0.0.1", "10.0.0.3"), rows.stream().map(CacheInfo::getKey).toList());
        assertEquals(3, rows.getFirst().getValue().intValue());
    }

}