package im.zhaojun.zfile.module.share.service;

import im.zhaojun.zfile.module.share.mapper.ShareLinkMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;

/**
 * 将分享访问和下载次数先累积在内存，达到阈值或定时间隔后写库，减少高频写入。
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class ShareLinkAccessCounterService {

    @Resource
    private ShareLinkMapper shareLinkMapper;

    /**
     * 单个分享链接的访问或下载计数累积到该值时立即写库
     */
    private static final int BUFFER_FLUSH_THRESHOLD = 10;

    /**
     * 缓冲区刷新间隔（定时任务每隔多长时间触发一次刷新操作，单位：毫秒）
     */
    private static final long BUFFER_FLUSH_INTERVAL_MILLIS = 5000L;

    private final ConcurrentMap<String, AtomicInteger> accessCountBuffer = new ConcurrentHashMap<>();

    private final ConcurrentMap<String, AtomicInteger> downloadCountBuffer = new ConcurrentHashMap<>();

    private ScheduledExecutorService bufferFlushScheduler;

    @PostConstruct
    public void initBufferFlushScheduler() {
        bufferFlushScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "share-link-buffer-flusher");
            thread.setDaemon(true);
            return thread;
        });
        bufferFlushScheduler.scheduleAtFixedRate(this::flushAllBuffersSafely,
                BUFFER_FLUSH_INTERVAL_MILLIS,
                BUFFER_FLUSH_INTERVAL_MILLIS,
                TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    public void shutdownBufferFlushScheduler() {
        if (bufferFlushScheduler != null) {
            bufferFlushScheduler.shutdown();
            try {
                if (!bufferFlushScheduler.awaitTermination(1, TimeUnit.SECONDS)) {
                    bufferFlushScheduler.shutdownNow();
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                bufferFlushScheduler.shutdownNow();
            }
        }
        flushAllBuffersSafely();
    }

    /**
     * 更新分享访问次数（先累加到缓冲区，满足条件后统一写入数据库）
     */
    public void incrementAccessCount(String shareKey) {
        bufferIncrement(shareKey, accessCountBuffer,
                (key, delta) -> shareLinkMapper.incrementAccessCount(key, delta), "访问");
    }

    /**
     * 更新分享下载次数（先累加到缓冲区，满足条件后统一写入数据库）
     */
    public void incrementDownloadCount(String shareKey) {
        bufferIncrement(shareKey, downloadCountBuffer,
                (key, delta) -> shareLinkMapper.incrementDownloadCount(key, delta), "下载");
    }

    private void bufferIncrement(String shareKey,
                                  ConcurrentMap<String, AtomicInteger> buffer,
                                  BiConsumer<String, Integer> flusher,
                                  String metricType) {
        AtomicInteger currentValue = new AtomicInteger();
        AtomicReference<AtomicInteger> counterReference = new AtomicReference<>();
        buffer.compute(shareKey, (key, counter) -> {
            AtomicInteger currentCounter = counter == null ? new AtomicInteger() : counter;
            currentValue.set(currentCounter.incrementAndGet());
            counterReference.set(currentCounter);
            return currentCounter;
        });
        int current = currentValue.get();
        if (current >= BUFFER_FLUSH_THRESHOLD) {
            drainSingleEntry(shareKey, buffer, counterReference.get(), flusher, metricType);
        }
    }

    private void flushAllBuffersSafely() {
        try {
            flushBuffer(accessCountBuffer,
                    (key, delta) -> shareLinkMapper.incrementAccessCount(key, delta), "访问");
            flushBuffer(downloadCountBuffer,
                    (key, delta) -> shareLinkMapper.incrementDownloadCount(key, delta), "下载");
        } catch (Exception ex) {
            log.warn("刷新分享链接访问/下载次数缓冲区失败", ex);
        }
    }

    private void flushBuffer(ConcurrentMap<String, AtomicInteger> buffer,
                              BiConsumer<String, Integer> flusher,
                              String metricType) {
        for (Map.Entry<String, AtomicInteger> entry : buffer.entrySet()) {
            drainSingleEntry(entry.getKey(), buffer, entry.getValue(), flusher, metricType);
        }
    }

    private void drainSingleEntry(String shareKey,
                                  ConcurrentMap<String, AtomicInteger> buffer,
                                  AtomicInteger counter,
                                  BiConsumer<String, Integer> flusher,
                                  String metricType) {
        AtomicInteger deltaHolder = new AtomicInteger();
        buffer.computeIfPresent(shareKey, (key, currentCounter) -> {
            if (!(currentCounter.get() == counter.get())) {
                return currentCounter;
            }
            deltaHolder.set(currentCounter.getAndSet(0));
            return null;
        });
        int delta = deltaHolder.get();
        if (delta <= 0) {
            return;
        }
        try {
            flusher.accept(shareKey, delta);
            if (log.isDebugEnabled()) {
                log.debug("刷新分享链接 {} 的{}次数增量 {}", shareKey, metricType, delta);
            }
        } catch (Exception ex) {
            buffer.compute(shareKey, (key, currentCounter) -> {
                AtomicInteger targetCounter = currentCounter == null ? new AtomicInteger() : currentCounter;
                targetCounter.addAndGet(delta);
                return targetCounter;
            });
            log.warn("刷新分享链接 {} 的{}增量 {} 失败", shareKey, metricType, delta, ex);
        }
    }

}