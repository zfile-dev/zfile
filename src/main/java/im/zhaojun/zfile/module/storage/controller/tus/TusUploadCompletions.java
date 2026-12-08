package im.zhaojun.zfile.module.storage.controller.tus;

import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * 记录 tus 会话转存到存储源的执行与结果。同一会话只转存一次：并发或重试的完成请求等待首个请求的结果；
 * 结果在转存结束后保留一段时间，客户端在等待期间断开连接后重试仍能取得同一结果。
 *
 * @author zhaojun
 */
class TusUploadCompletions {

    private static final ScheduledExecutorService KEEP_ALIVE_SCHEDULER = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "tus-completion-keep-alive");
        thread.setDaemon(true);
        return thread;
    });

    private final Map<String, Entry> entries = new ConcurrentHashMap<>();

    private final Duration keepAliveInterval;

    private final Duration resultRetention;

    TusUploadCompletions() {
        this(Duration.ofSeconds(10), Duration.ofMinutes(10));
    }

    TusUploadCompletions(Duration keepAliveInterval, Duration resultRetention) {
        this.keepAliveInterval = keepAliveInterval;
        this.resultRetention = resultRetention;
    }

    /**
     * 获取会话正在执行或仍在保留期内的转存结果.
     *
     * @param   key
     *          会话标识
     * @return  转存结果，没有记录时返回 null
     */
    CompletableFuture<TusUploadCompletionOutcome> find(String key) {
        removeExpired();
        Entry entry = entries.get(key);
        return entry == null ? null : entry.result;
    }

    /**
     * 会话没有执行中或保留中的转存时在当前线程执行转存，否则不执行.
     *
     * @param   key
     *          会话标识
     * @param   transfer
     *          转存操作
     * @return  会话的转存结果，及本次调用是否执行了转存
     */
    Submission submit(String key, Supplier<TusUploadCompletionOutcome> transfer) {
        removeExpired();
        Entry created = new Entry();
        Entry existing = entries.putIfAbsent(key, created);
        if (existing != null) {
            return new Submission(existing.result, false);
        }
        try {
            created.result.complete(transfer.get());
        } catch (RuntimeException | Error e) {
            created.result.completeExceptionally(e);
            throw e;
        } finally {
            created.finishedAtNanos = System.nanoTime();
        }
        return new Submission(created.result, true);
    }

    /**
     * 立即以 200 提交响应，并按固定间隔写入空白字符，直到返回值关闭。反向代理按两次收到数据的间隔判断读超时，
     * 空白字符不影响随后写入的 JSON 解析.
     *
     * @param   response
     *          HTTP 响应
     * @return  关闭后停止写入的保活任务
     */
    KeepAlive keepAlive(HttpServletResponse response) throws IOException {
        response.flushBuffer();
        KeepAlive keepAlive = new KeepAlive(response);
        long intervalMillis = keepAliveInterval.toMillis();
        keepAlive.task = KEEP_ALIVE_SCHEDULER.scheduleWithFixedDelay(keepAlive::beat,
                intervalMillis, intervalMillis, TimeUnit.MILLISECONDS);
        return keepAlive;
    }

    private void removeExpired() {
        long now = System.nanoTime();
        entries.values().removeIf(entry -> entry.finishedAtNanos != null
                && now - entry.finishedAtNanos >= resultRetention.toNanos());
    }

    /**
     * 转存结果及本次调用是否执行了转存.
     *
     * @param   result
     *          会话的转存结果
     * @param   executed
     *          本次调用是否执行了转存
     */
    record Submission(CompletableFuture<TusUploadCompletionOutcome> result, boolean executed) {

    }

    private static class Entry {

        private final CompletableFuture<TusUploadCompletionOutcome> result = new CompletableFuture<>();

        private volatile Long finishedAtNanos;

    }

    static class KeepAlive implements AutoCloseable {

        private final HttpServletResponse response;

        private ScheduledFuture<?> task;

        private boolean closed;

        private KeepAlive(HttpServletResponse response) {
            this.response = response;
        }

        private synchronized void beat() {
            if (closed) {
                return;
            }
            try {
                response.getOutputStream().write(' ');
                response.flushBuffer();
            } catch (IOException e) {
                // 客户端已断开时停止写入；转存继续进行，结果保留给重试的完成请求。
                closed = true;
            }
        }

        /**
         * 停止写入空白字符。返回后不再有写入，调用方可以写出最终结果.
         */
        @Override
        public synchronized void close() {
            closed = true;
            task.cancel(false);
        }

    }

}