package im.zhaojun.zfile.core.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Lazy 延迟初始化工具类测试
 *
 * @author zhaojun
 */
@DisplayName("Lazy 延迟初始化工具类测试")
class LazyTest {

    @Nested
    @DisplayName("构造函数测试")
    class ConstructorTest {

        @Test
        @DisplayName("supplier 为 null 时应抛异常")
        void constructor_nullSupplier() {
            assertThrows(NullPointerException.class, () -> new Lazy<>(null));
        }

    }

    @Nested
    @DisplayName("get 方法测试")
    class GetTest {

        @Test
        @DisplayName("延迟初始化 - 首次调用时执行 supplier")
        void get_lazyInitialization() {
            AtomicInteger counter = new AtomicInteger(0);
            Lazy<String> lazy = new Lazy<>(() -> {
                counter.incrementAndGet();
                return "hello";
            });

            // supplier 尚未执行
            assertEquals(0, counter.get());

            // 首次调用 get()
            String result = lazy.get();
            assertEquals("hello", result);
            assertEquals(1, counter.get());
        }

        @Test
        @DisplayName("多次调用 get() 只执行一次 supplier")
        void get_singleExecution() {
            AtomicInteger counter = new AtomicInteger(0);
            Lazy<Integer> lazy = new Lazy<>(() -> counter.incrementAndGet());

            // 调用多次
            lazy.get();
            lazy.get();
            lazy.get();

            // supplier 只执行一次
            assertEquals(1, counter.get());
        }

        @Test
        @DisplayName("supplier 返回 null 时不缓存，下次调用重新执行")
        void get_nullValue() {
            AtomicInteger counter = new AtomicInteger(0);
            Lazy<String> lazy = new Lazy<>(() -> {
                counter.incrementAndGet();
                return null;
            });

            assertNull(lazy.get());
            assertNull(lazy.get());

            assertEquals(2, counter.get());
        }

    }

    @Nested
    @DisplayName("线程安全测试")
    class ThreadSafetyTest {

        @Test
        @DisplayName("多线程并发访问只初始化一次")
        void get_concurrent() throws InterruptedException {
            AtomicInteger counter = new AtomicInteger(0);
            CountDownLatch supplierStartedLatch = new CountDownLatch(1);
            CountDownLatch releaseSupplierLatch = new CountDownLatch(1);
            Lazy<Integer> lazy = new Lazy<>(() -> {
                supplierStartedLatch.countDown();
                try {
                    assertTrue(releaseSupplierLatch.await(1, TimeUnit.SECONDS));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    fail("等待释放 supplier 时被中断");
                }
                return counter.incrementAndGet();
            });

            int threadCount = 20;
            CountDownLatch startLatch = new CountDownLatch(1);
            CountDownLatch endLatch = new CountDownLatch(threadCount);

            ExecutorService executor = Executors.newFixedThreadPool(threadCount);
            for (int i = 0; i < threadCount; i++) {
                executor.submit(() -> {
                    try {
                        startLatch.await(); // 等待所有线程就绪
                        lazy.get();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        endLatch.countDown();
                    }
                });
            }

            startLatch.countDown(); // 同时启动所有线程
            assertTrue(supplierStartedLatch.await(1, TimeUnit.SECONDS));
            releaseSupplierLatch.countDown();
            assertTrue(endLatch.await(1, TimeUnit.SECONDS));
            executor.shutdown();

            // supplier 只执行一次
            assertEquals(1, counter.get());
        }

        @Test
        @DisplayName("多线程并发获取返回相同值")
        void get_concurrentSameValue() throws InterruptedException {
            Lazy<Object> lazy = new Lazy<>(Object::new);

            int threadCount = 10;
            Object[] results = new Object[threadCount];
            CountDownLatch latch = new CountDownLatch(threadCount);

            ExecutorService executor = Executors.newFixedThreadPool(threadCount);
            for (int i = 0; i < threadCount; i++) {
                final int index = i;
                executor.submit(() -> {
                    results[index] = lazy.get();
                    latch.countDown();
                });
            }

            latch.await();
            executor.shutdown();

            // 所有线程获取的是同一个对象
            Object first = results[0];
            for (int i = 1; i < threadCount; i++) {
                assertSame(first, results[i]);
            }
        }

    }

}