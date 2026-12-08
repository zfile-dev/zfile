package im.zhaojun.zfile.module.storage.controller.tus;

import im.zhaojun.zfile.core.exception.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link TusUploadCompletions} 测试.
 *
 * @author zhaojun
 */
@DisplayName("tus 会话转存的执行与结果保留")
class TusUploadCompletionsTest {

    private static final TusUploadCompletionOutcome WRITTEN = TusUploadCompletionOutcome.written("a.txt");

    @Test
    @DisplayName("同一会话转存进行中再次提交时不重复执行，并取得同一结果")
    void submit_whileTransferRunning_shouldShareResult() throws Exception {
        TusUploadCompletions completions = new TusUploadCompletions();
        CountDownLatch transferStarted = new CountDownLatch(1);
        CountDownLatch releaseTransfer = new CountDownLatch(1);
        AtomicInteger transfers = new AtomicInteger();
        CompletableFuture<TusUploadCompletions.Submission> first = CompletableFuture.supplyAsync(
                () -> completions.submit("upload:7", () -> {
                    transfers.incrementAndGet();
                    transferStarted.countDown();
                    await(releaseTransfer);
                    return WRITTEN;
                }));
        assertTrue(transferStarted.await(5, TimeUnit.SECONDS));

        TusUploadCompletions.Submission second = completions.submit("upload:7", () -> {
            transfers.incrementAndGet();
            return TusUploadCompletionOutcome.skippedWrite();
        });
        releaseTransfer.countDown();

        assertFalse(second.executed());
        assertSame(WRITTEN, second.result().get(5, TimeUnit.SECONDS));
        assertTrue(first.get(5, TimeUnit.SECONDS).executed());
        assertEquals(1, transfers.get());
    }

    @Test
    @DisplayName("保留期内可以取得已结束的转存结果")
    void find_withinRetention_shouldReturnResult() {
        TusUploadCompletions completions = new TusUploadCompletions();
        completions.submit("upload:7", () -> WRITTEN);

        assertSame(WRITTEN, completions.find("upload:7").join());
    }

    @Test
    @DisplayName("超过保留期后不再保留结果，同一会话可以重新转存")
    void submit_afterRetention_shouldRunTransferAgain() {
        TusUploadCompletions completions = new TusUploadCompletions(Duration.ofSeconds(10), Duration.ZERO);
        completions.submit("upload:7", () -> WRITTEN);

        assertNull(completions.find("upload:7"));
        assertTrue(completions.submit("upload:7", TusUploadCompletionOutcome::skippedWrite).executed());
    }

    @Test
    @DisplayName("转存抛出异常时保留异常结果，等待中的请求不会一直阻塞")
    void submit_transferThrows_shouldCompleteResultExceptionally() {
        TusUploadCompletions completions = new TusUploadCompletions();
        IllegalStateException failure = new IllegalStateException("transfer failed");

        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> completions.submit("upload:7", () -> {
                    throw failure;
                })));
        assertTrue(completions.find("upload:7").isCompletedExceptionally());
    }

    @Test
    @DisplayName("保活立即提交响应，定期写入空白字符直到关闭")
    void keepAlive_shouldCommitResponseAndWriteWhitespaceUntilClosed() throws Exception {
        TusUploadCompletions completions = new TusUploadCompletions(Duration.ofMillis(20), Duration.ofMinutes(10));
        MockHttpServletResponse response = new MockHttpServletResponse();

        TusUploadCompletions.KeepAlive keepAlive = completions.keepAlive(response);
        assertTrue(response.isCommitted());
        awaitContentLength(response, 2);
        keepAlive.close();
        String written = response.getContentAsString(StandardCharsets.UTF_8);
        response.getOutputStream().write(ErrorCode.BIZ_UPLOAD_FILE_ERROR.getCode().getBytes(StandardCharsets.UTF_8));
        // 保活任务共用单线程调度器并按计划时间执行：之后开启的保活首次写入时，已关闭的保活若仍在调度，其下一次写入必然已先执行。
        MockHttpServletResponse laterResponse = new MockHttpServletResponse();
        try (TusUploadCompletions.KeepAlive ignored = completions.keepAlive(laterResponse)) {
            awaitContentLength(laterResponse, 1);
        }

        assertTrue(written.length() >= 2);
        assertTrue(written.isBlank());
        assertEquals(written + ErrorCode.BIZ_UPLOAD_FILE_ERROR.getCode(),
                response.getContentAsString(StandardCharsets.UTF_8));
    }

    private static void awaitContentLength(MockHttpServletResponse response, int length) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (response.getContentAsByteArray().length < length) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("等待保活写入超时");
            }
            TimeUnit.MILLISECONDS.sleep(5);
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("等待放行转存超时");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

}