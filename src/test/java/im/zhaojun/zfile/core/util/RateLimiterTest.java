package im.zhaojun.zfile.core.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

import static org.junit.jupiter.api.Assertions.*;

/**
 * RateLimiter 限流器测试
 *
 * @author zhaojun
 */
@DisplayName("RateLimiter 限流器测试")
class RateLimiterTest {

    @Nested
    @DisplayName("create 方法测试")
    class CreateTest {

        @Test
        @DisplayName("创建限流器 - 正常速率")
        void create_normalRate() {
            RateLimiter limiter = RateLimiter.create(10.0);
            assertNotNull(limiter);
            assertEquals(10.0, limiter.getRate());
        }

        @Test
        @DisplayName("创建限流器 - 非法速率应抛异常")
        void create_invalidRate() {
            assertThrows(IllegalArgumentException.class, () -> RateLimiter.create(0));
            assertThrows(IllegalArgumentException.class, () -> RateLimiter.create(-1));
        }

    }

    @Nested
    @DisplayName("setRate 方法测试")
    class SetRateTest {

        @Test
        @DisplayName("设置非法速率应抛异常")
        void setRate_invalid() {
            RateLimiter limiter = RateLimiter.create(10.0);
            assertThrows(IllegalArgumentException.class, () -> limiter.setRate(0));
            assertThrows(IllegalArgumentException.class, () -> limiter.setRate(-5));
        }

    }

    @Nested
    @DisplayName("acquire 方法测试")
    class AcquireTest {

        @Test
        @DisplayName("获取非法数量令牌应抛异常")
        void acquire_invalidPermits() {
            RateLimiter limiter = RateLimiter.create(10.0);
            assertThrows(IllegalArgumentException.class, () -> limiter.acquire(0));
            assertThrows(IllegalArgumentException.class, () -> limiter.acquire(-1));
        }

        @Test
        @DisplayName("限流效果验证 - 低速率")
        void acquire_rateLimitEffect() {
            RateLimiter limiter = RateLimiter.create(100.0); // 每秒100个

            long startNanos = System.nanoTime();
            for (int i = 0; i < 10; i++) {
                limiter.acquire();
            }
            long elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000;

            // 首次不等待，其后 9 次各间隔 10ms，理论下限 90ms；下限取其 0.8 倍。
            assertTrue(elapsedMillis >= 72, "10 次 acquire 耗时应不低于限速下限，实际 " + elapsedMillis + "ms");
        }

    }

    @Nested
    @DisplayName("tryAcquire 方法测试")
    class TryAcquireTest {

        @Test
        @DisplayName("尝试获取令牌 - 成功")
        void tryAcquire_success() {
            RateLimiter limiter = RateLimiter.create(1000.0);
            assertTrue(limiter.tryAcquire());
        }

        @Test
        @DisplayName("尝试获取多个令牌 - 成功")
        void tryAcquire_multipleSuccess() {
            RateLimiter limiter = RateLimiter.create(1000.0);
            assertTrue(limiter.tryAcquire(5));
        }

        @Test
        @DisplayName("尝试获取令牌 - 失败（令牌不足）")
        void tryAcquire_fail() {
            RateLimiter limiter = RateLimiter.create(1.0); // 每秒1个
            limiter.acquire(); // 消耗令牌
            assertFalse(limiter.tryAcquire()); // 立即尝试应该失败
        }

        @Test
        @DisplayName("尝试获取非法数量令牌应抛异常")
        void tryAcquire_invalidPermits() {
            RateLimiter limiter = RateLimiter.create(10.0);
            assertThrows(IllegalArgumentException.class, () -> limiter.tryAcquire(0));
            assertThrows(IllegalArgumentException.class, () -> limiter.tryAcquire(-1));
        }

    }

    @Nested
    @DisplayName("突发请求测试")
    class BurstTest {

        @Test
        @DisplayName("突发请求 - 使用累积令牌")
        void burst_useStoredPermits() {
            RateLimiter limiter = RateLimiter.create(10.0); // 每秒10个，最多存储10个

            // 至少经过 0.5 秒才开始取令牌，应已积累约 5 个令牌；循环保证最短等待，不受调度提前唤醒影响。
            long deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(500);
            while (System.nanoTime() < deadlineNanos) {
                LockSupport.parkNanos(deadlineNanos - System.nanoTime());
            }

            for (int i = 0; i < 3; i++) {
                assertEquals(0.0, limiter.acquire(), "累积令牌不应预留等待");
            }
        }

    }

}