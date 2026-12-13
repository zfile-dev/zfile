package im.zhaojun.zfile.module.share.service;

import cn.hutool.crypto.digest.DigestUtil;
import im.zhaojun.zfile.core.config.redis.RedisRuntimeMode;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

@Component
public class ShareAccessLimiter {

    private static final int MAX_MISSING_KEYS = 10;

    private static final int MAX_PASSWORD_FAILURES = 10;

    private static final long PASSWORD_WINDOW_MILLIS = Duration.ofMinutes(5).toMillis();

    private static final long LOOKUP_WINDOW_MILLIS = Duration.ofMinutes(1).toMillis();

    // 使用 Redis 时钟，使多个实例按同一个滑动窗口清理、判定和记录。
    private static final DefaultRedisScript<Long> CHECK_OR_RECORD = new DefaultRedisScript<>("""
            local time = redis.call('TIME')
            local now = time[1] * 1000 + math.floor(time[2] / 1000)
            redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', now - tonumber(ARGV[1]))
            if redis.call('ZCARD', KEYS[1]) >= tonumber(ARGV[2]) then
                return 0
            end
            if ARGV[3] then
                redis.call('ZADD', KEYS[1], now, ARGV[3])
                redis.call('PEXPIRE', KEYS[1], ARGV[1])
            end
            return 1
            """, Long.class);

    private final StringRedisTemplate redis;

    private final LongSupplier clock;

    private final Map<String, Map<String, Long>> expiresByBucket = new HashMap<>();

    @Autowired
    ShareAccessLimiter(RedisRuntimeMode mode, ObjectProvider<StringRedisTemplate> templates) {
        this(mode.isRedisConfigured() ? templates.getObject() : null,
                () -> TimeUnit.NANOSECONDS.toMillis(System.nanoTime()));
    }

    ShareAccessLimiter(StringRedisTemplate redis, LongSupplier clock) {
        this.redis = redis;
        this.clock = clock;
    }

    void checkLookupAllowed(String ip) {
        checkOrRecord("zfile:share:missing:" + ip, LOOKUP_WINDOW_MILLIS, MAX_MISSING_KEYS, null);
    }

    void recordMissing(String ip, String shareKey) {
        checkOrRecord("zfile:share:missing:" + ip, LOOKUP_WINDOW_MILLIS, MAX_MISSING_KEYS,
                DigestUtil.sha256Hex(shareKey));
    }

    void checkPasswordAttempt(String ip, String shareKey, boolean failed) {
        // 每次错密独立计数，即使同时提交相同密码；计数记录里只保存随机标识。
        String attempt = failed ? UUID.randomUUID().toString() : null;
        checkOrRecord("zfile:share:password:" + ip + "/" + shareKey, PASSWORD_WINDOW_MILLIS,
                MAX_PASSWORD_FAILURES, attempt);
    }

    private void checkOrRecord(String bucket, long windowMillis, int limit, String member) {
        boolean allowed;
        if (redis == null) {
            allowed = checkOrRecordLocally(bucket, windowMillis, limit, member);
        } else {
            List<String> keys = List.of(bucket);
            String window = Long.toString(windowMillis);
            String maxCount = Integer.toString(limit);
            Long result = member == null
                    ? redis.execute(CHECK_OR_RECORD, keys, window, maxCount)
                    : redis.execute(CHECK_OR_RECORD, keys, window, maxCount, member);
            allowed = Long.valueOf(1).equals(result);
        }
        if (!allowed) {
            throw new BizException(ErrorCode.BIZ_ACCESS_TOO_FREQUENT);
        }
    }

    private synchronized boolean checkOrRecordLocally(String bucket, long windowMillis, int limit, String member) {
        long now = clock.getAsLong();
        Map<String, Long> entries = expiresByBucket.get(bucket);
        if (entries != null) {
            entries.values().removeIf(expiresAt -> expiresAt <= now);
            if (entries.size() >= limit) {
                return false;
            }
        }
        if (member != null) {
            expiresByBucket.computeIfAbsent(bucket, ignored -> new HashMap<>()).put(member, now + windowMillis);
        }
        return true;
    }

    @Scheduled(fixedDelay = 60_000)
    synchronized void removeExpiredClients() {
        long now = clock.getAsLong();
        expiresByBucket.values().removeIf(entries -> entries.values().stream().allMatch(expiresAt -> expiresAt <= now));
    }

}