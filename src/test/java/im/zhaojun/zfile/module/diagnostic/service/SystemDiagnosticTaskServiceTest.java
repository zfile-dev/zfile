package im.zhaojun.zfile.module.diagnostic.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.diagnostic.model.enums.DiagnosticItemState;
import im.zhaojun.zfile.module.diagnostic.model.enums.DiagnosticStatus;
import im.zhaojun.zfile.module.diagnostic.model.enums.DiagnosticTaskStatus;
import im.zhaojun.zfile.module.diagnostic.model.request.SystemDiagnosticRequest;
import im.zhaojun.zfile.module.diagnostic.model.request.SystemDiagnosticRetryRequest;
import im.zhaojun.zfile.module.diagnostic.model.result.DiagnosticItemResult;
import im.zhaojun.zfile.module.diagnostic.model.result.SystemDiagnosticResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("系统诊断任务服务测试")
class SystemDiagnosticTaskServiceTest {

    private static final String CATEGORY = "基础环境";

    private static final long AWAIT_TIMEOUT_MS = 5000;

    private final ScriptedDiagnosticService systemDiagnosticService = new ScriptedDiagnosticService();

    private volatile Integer currentUserId = 1;

    private SystemDiagnosticTaskService taskService;

    private ExecutorService executor;

    /** 测试结束时统一放行阻塞探针，避免线程池关闭时仍有探针挂起 */
    private final List<CountDownLatch> latches = new ArrayList<>();

    @BeforeEach
    void setUp() {
        executor = Executors.newFixedThreadPool(4);
        taskService = newTaskService();
    }

    @AfterEach
    void tearDown() {
        latches.forEach(CountDownLatch::countDown);
        executor.shutdownNow();
    }

    @Nested
    @DisplayName("逐项进度")
    class ProgressTest {

        @Test
        @DisplayName("任务创建后立即返回全部诊断项占位")
        void start_returnsAllItemsAsPlaceholder() {
            CountDownLatch blocker = blocker();
            givenProbes(healthyProbe("database", "数据库"), blockingProbe("mail", "SMTP 连接", blocker));

            SystemDiagnosticResult snapshot = taskService.start(null);

            assertEquals(DiagnosticTaskStatus.RUNNING, snapshot.getTaskStatus());
            assertEquals(2, snapshot.getTotalCount());
            assertEquals(2, snapshot.getItems().size());
            assertEquals("数据库", snapshot.getItems().get(0).getName());
            assertEquals("SMTP 连接", snapshot.getItems().get(1).getName());
        }

        @Test
        @DisplayName("已完成的诊断项在其他项仍在检测时即可查询到结论")
        void progress_exposesFinishedItemBeforeTaskCompleted() {
            CountDownLatch blocker = blocker();
            givenProbes(healthyProbe("database", "数据库"), blockingProbe("mail", "SMTP 连接", blocker));

            String taskId = taskService.start(null).getTaskId();
            SystemDiagnosticResult snapshot = awaitFinishedCount(taskId, 1);

            assertEquals(DiagnosticTaskStatus.RUNNING, snapshot.getTaskStatus());
            assertEquals(1, snapshot.getFinishedCount());
            assertEquals(1, snapshot.getHealthyCount());

            DiagnosticItemResult database = snapshot.getItems().get(0);
            assertEquals(DiagnosticItemState.FINISHED, database.getState());
            assertEquals(DiagnosticStatus.HEALTHY, database.getStatus());

            DiagnosticItemResult mail = snapshot.getItems().get(1);
            assertTrue(mail.getState() != DiagnosticItemState.FINISHED);
            assertNull(mail.getStatus());
        }

        @Test
        @DisplayName("全部诊断项结束后任务状态、完成时间与结果一致")
        void progress_completesAfterAllProbesFinished() {
            CountDownLatch gate = blocker();
            givenProbes(gatedProbe("database", "数据库", gate, DiagnosticStatus.HEALTHY),
                    gatedProbe("mail", "SMTP 连接", gate, DiagnosticStatus.FAILED));

            String taskId = taskService.start(null).getTaskId();
            assertEquals(DiagnosticTaskStatus.RUNNING, taskService.progress(taskId).getTaskStatus());
            gate.countDown();
            SystemDiagnosticResult snapshot = awaitTerminal(taskId);

            assertEquals(DiagnosticTaskStatus.COMPLETED, snapshot.getTaskStatus());
            assertEquals(2, snapshot.getFinishedCount());
            assertEquals(1, snapshot.getHealthyCount());
            assertEquals(1, snapshot.getFailedCount());
            assertEquals(DiagnosticStatus.FAILED, snapshot.getStatus());
            assertTrue(snapshot.getCheckedAt() > 0);
        }

        @Test
        @DisplayName("诊断项异常时记录失败结果")
        void progress_probeExceptionRecordsFailure() {
            givenProbes(probe("database", "数据库", () -> {
                throw new IllegalStateException("诊断执行失败");
            }));

            String taskId = taskService.start(null).getTaskId();
            SystemDiagnosticResult snapshot = awaitTerminal(taskId);

            assertEquals(DiagnosticStatus.FAILED, snapshot.getItems().get(0).getStatus());
            assertEquals("检测失败，请查看服务端日志", snapshot.getItems().get(0).getMessage());
        }

    }

    @Nested
    @DisplayName("任务生命周期")
    class LifecycleTest {

        @Test
        @DisplayName("停止诊断后未完成的诊断项标记为已跳过")
        void cancel_marksUnfinishedItemsAsSkipped() {
            CountDownLatch blocker = blocker();
            givenProbes(healthyProbe("database", "数据库"), blockingProbe("mail", "SMTP 连接", blocker));

            String taskId = taskService.start(null).getTaskId();
            awaitFinishedCount(taskId, 1);
            SystemDiagnosticResult snapshot = taskService.cancel(taskId);

            assertEquals(DiagnosticTaskStatus.CANCELLED, snapshot.getTaskStatus());
            assertEquals(2, snapshot.getFinishedCount());
            assertEquals(DiagnosticStatus.HEALTHY, snapshot.getItems().get(0).getStatus());

            DiagnosticItemResult mail = snapshot.getItems().get(1);
            assertEquals(DiagnosticItemState.FINISHED, mail.getState());
            assertEquals(DiagnosticStatus.SKIPPED, mail.getStatus());
            assertEquals("已手动停止检测", mail.getMessage());
        }

        @Test
        @DisplayName("停止后放行的探针结果不再覆盖已跳过的诊断项")
        void cancel_ignoresLateProbeResults() throws InterruptedException {
            CountDownLatch blocker = blocker();
            givenProbes(healthyProbe("database", "数据库"), blockingProbe("mail", "SMTP 连接", blocker));

            String taskId = taskService.start(null).getTaskId();
            awaitFinishedCount(taskId, 1);
            taskService.cancel(taskId);
            blocker.countDown();
            executor.shutdown();
            assertTrue(executor.awaitTermination(AWAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS));

            SystemDiagnosticResult snapshot = taskService.progress(taskId);
            assertEquals(DiagnosticTaskStatus.CANCELLED, snapshot.getTaskStatus());
            assertEquals(DiagnosticStatus.SKIPPED, snapshot.getItems().get(1).getStatus());
        }

        @Test
        @DisplayName("停止后仍在排队的探针不再发起真实探测")
        void cancel_skipsQueuedProbes() throws InterruptedException {
            useSingleThreadExecutor();
            CountDownLatch blocker = blocker();
            AtomicBoolean queuedProbeExecuted = new AtomicBoolean();
            givenProbes(blockingProbe("mail", "SMTP 连接", blocker),
                    probe("database", "数据库", () -> {
                        queuedProbeExecuted.set(true);
                        return DiagnosticItemResult.of("database", CATEGORY, "数据库",
                                DiagnosticStatus.HEALTHY, "检测正常", 1);
                    }));

            String taskId = taskService.start(null).getTaskId();
            taskService.cancel(taskId);
            blocker.countDown();
            executor.shutdown();
            assertTrue(executor.awaitTermination(AWAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS));

            assertFalse(queuedProbeExecuted.get());
            SystemDiagnosticResult snapshot = taskService.progress(taskId);
            assertEquals(DiagnosticStatus.SKIPPED, snapshot.getItems().get(1).getStatus());
        }

        @Test
        @DisplayName("同一管理员再次发起诊断会停止上一个未结束的任务")
        void start_cancelsPreviousRunningTask() {
            CountDownLatch blocker = blocker();
            givenProbes(blockingProbe("mail", "SMTP 连接", blocker));

            String firstTaskId = taskService.start(null).getTaskId();
            taskService.start(null);

            SystemDiagnosticResult snapshot = taskService.progress(firstTaskId);
            assertEquals(DiagnosticTaskStatus.CANCELLED, snapshot.getTaskStatus());
            assertEquals("已被新一轮诊断替换", snapshot.getItems().get(0).getMessage());
        }

        @Test
        @DisplayName("查询不存在的任务抛出业务异常")
        void progress_unknownTaskThrows() {
            BizException exception = assertThrows(BizException.class,
                    () -> taskService.progress("not-exist"));

            assertEquals(ErrorCode.BIZ_DIAGNOSTIC_TASK_NOT_FOUND.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("查询其他管理员的任务抛出业务异常")
        void progress_otherUserTaskThrows() {
            givenProbes(healthyProbe("database", "数据库"));
            String taskId = taskService.start(null).getTaskId();

            currentUserId = 2;
            BizException exception = assertThrows(BizException.class, () -> taskService.progress(taskId));

            assertEquals(ErrorCode.BIZ_DIAGNOSTIC_TASK_NOT_FOUND.getCode(), exception.getCode());
        }

    }

    @Nested
    @DisplayName("诊断项重试")
    class RetryTest {

        @Test
        @DisplayName("只重跑指定诊断项，其余项结论原样保留")
        void retry_rerunsOnlyRequestedItems() {
            givenProbes(healthyProbe("database", "数据库"), failedProbe("mail", "SMTP 连接"));
            String taskId = taskService.start(null).getTaskId();
            awaitTerminal(taskId);

            // 重试时 mail 已恢复正常, database 的探针不应再被执行
            AtomicBoolean databaseReRun = new AtomicBoolean();
            givenProbes(probe("database", "数据库", () -> {
                databaseReRun.set(true);
                return DiagnosticItemResult.of("database", CATEGORY, "数据库",
                        DiagnosticStatus.HEALTHY, "检测正常", 1);
            }), healthyProbe("mail", "SMTP 连接"));

            taskService.retry(retryRequest(taskId, "mail"));
            SystemDiagnosticResult snapshot = awaitTerminal(taskId);

            assertFalse(databaseReRun.get(), "未被指定的诊断项不应重跑");
            assertEquals(2, snapshot.getHealthyCount());
            assertEquals(0, snapshot.getFailedCount());
            assertEquals(DiagnosticStatus.HEALTHY, snapshot.getStatus());
        }

        @Test
        @DisplayName("重试按最新配置重新编排探针")
        void retry_replansWithLatestConfig() {
            givenProbes(failedProbe("mail", "SMTP 连接"));
            String taskId = taskService.start(null).getTaskId();
            awaitTerminal(taskId);

            givenProbes(healthyProbe("mail", "SMTP 连接"));
            taskService.retry(retryRequest(taskId, "mail"));
            SystemDiagnosticResult snapshot = awaitTerminal(taskId);

            assertEquals(DiagnosticStatus.HEALTHY, snapshot.getItems().get(0).getStatus());
            assertEquals("检测正常", snapshot.getItems().get(0).getMessage());
        }

        @Test
        @DisplayName("重试使已结束的任务回到执行中")
        void retry_reopensTerminalTask() {
            CountDownLatch blocker = blocker();
            givenProbes(failedProbe("mail", "SMTP 连接"));
            String taskId = taskService.start(null).getTaskId();
            awaitTerminal(taskId);

            givenProbes(blockingProbe("mail", "SMTP 连接", blocker));
            SystemDiagnosticResult snapshot = taskService.retry(retryRequest(taskId, "mail"));

            assertEquals(DiagnosticTaskStatus.RUNNING, snapshot.getTaskStatus());
            assertEquals(0, snapshot.getFinishedCount());
            assertEquals(0, snapshot.getCheckedAt());
        }

        @Test
        @DisplayName("上一轮被取消的陈旧探针不会污染重试结果")
        void retry_ignoresStaleProbeFromCancelledRun() throws InterruptedException {
            CountDownLatch stale = blocker();
            CountDownLatch staleStarted = new CountDownLatch(1);
            givenProbes(blockingProbe("mail", "SMTP 连接", staleStarted, stale));
            String taskId = taskService.start(null).getTaskId();
            assertTrue(staleStarted.await(AWAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS));
            taskService.cancel(taskId);

            givenProbes(failedProbe("mail", "SMTP 连接"));
            taskService.retry(retryRequest(taskId, "mail"));
            SystemDiagnosticResult snapshot = awaitTerminal(taskId);

            // 放行上一轮的探针, 它返回 HEALTHY, 但代次已变更, 不得覆盖重试写入的结论
            stale.countDown();
            executor.shutdown();
            assertTrue(executor.awaitTermination(AWAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS));

            SystemDiagnosticResult after = taskService.progress(taskId);
            assertEquals(DiagnosticStatus.FAILED, snapshot.getItems().get(0).getStatus());
            assertEquals(DiagnosticStatus.FAILED, after.getItems().get(0).getStatus());
            assertEquals(1, after.getFailedCount());
        }

        @Test
        @DisplayName("任务仍在执行时重试为空操作")
        void retry_isNoOpWhileRunning() {
            CountDownLatch blocker = blocker();
            givenProbes(blockingProbe("mail", "SMTP 连接", blocker));
            String taskId = taskService.start(null).getTaskId();

            SystemDiagnosticResult snapshot = taskService.retry(retryRequest(taskId, "mail"));

            assertEquals(DiagnosticTaskStatus.RUNNING, snapshot.getTaskStatus());
            assertEquals(0, snapshot.getFinishedCount());
        }

        @Test
        @DisplayName("重试已不存在的诊断项时标记为已跳过而非卡在待检测")
        void retry_marksVanishedItemAsSkipped() {
            givenProbes(failedProbe("storage-1", "已删除的存储源"));
            String taskId = taskService.start(null).getTaskId();
            awaitTerminal(taskId);

            givenProbes(healthyProbe("database", "数据库"));
            SystemDiagnosticResult snapshot = taskService.retry(retryRequest(taskId, "storage-1"));

            DiagnosticItemResult item = snapshot.getItems().get(0);
            assertEquals(DiagnosticItemState.FINISHED, item.getState());
            assertEquals(DiagnosticStatus.SKIPPED, item.getStatus());
            assertEquals("该诊断项已不存在，请重新诊断", item.getMessage());
        }

    }

    private SystemDiagnosticRetryRequest retryRequest(String taskId, String... keys) {
        SystemDiagnosticRetryRequest request = new SystemDiagnosticRetryRequest();
        request.setTaskId(taskId);
        request.setKeys(List.of(keys));
        return request;
    }

    /** 换用单线程执行器, 制造「一个探针在执行、其余仍在排队」的确定性场景 */
    private void useSingleThreadExecutor() {
        executor.shutdownNow();
        executor = Executors.newSingleThreadExecutor();
        taskService = newTaskService();
    }

    private SystemDiagnosticTaskService newTaskService() {
        return new SystemDiagnosticTaskService(systemDiagnosticService, () -> currentUserId, executor);
    }

    private void givenProbes(DiagnosticPlan.Probe... probes) {
        systemDiagnosticService.probes = List.of(probes);
    }

    private CountDownLatch blocker() {
        CountDownLatch latch = new CountDownLatch(1);
        latches.add(latch);
        return latch;
    }

    private DiagnosticPlan.Probe healthyProbe(String key, String name) {
        return probe(key, name, () -> DiagnosticItemResult.of(key, CATEGORY, name,
                DiagnosticStatus.HEALTHY, "检测正常", 1));
    }

    private DiagnosticPlan.Probe failedProbe(String key, String name) {
        return probe(key, name, () -> DiagnosticItemResult.of(key, CATEGORY, name,
                DiagnosticStatus.FAILED, "检测失败", 1));
    }

    private DiagnosticPlan.Probe blockingProbe(String key, String name, CountDownLatch blocker) {
        return blockingProbe(key, name, null, blocker);
    }

    private DiagnosticPlan.Probe blockingProbe(String key, String name, CountDownLatch started,
                                               CountDownLatch blocker) {
        return probe(key, name, () -> {
            if (started != null) {
                started.countDown();
            }
            try {
                blocker.await(AWAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return DiagnosticItemResult.of(key, CATEGORY, name, DiagnosticStatus.HEALTHY, "检测正常", 1);
        });
    }

    private DiagnosticPlan.Probe gatedProbe(String key, String name, CountDownLatch gate,
                                            DiagnosticStatus status) {
        return probe(key, name, () -> {
            try {
                gate.await(AWAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return DiagnosticItemResult.of(key, CATEGORY, name, status, "检测完成", 1);
        });
    }

    private DiagnosticPlan.Probe probe(String key, String name, Supplier<DiagnosticItemResult> action) {
        return new DiagnosticPlan.Probe(key, CATEGORY, name, action);
    }

    /**
     * 按测试给定的探针编排计划，执行时直接运行探针，使探针抛出的异常交给任务服务处理。
     * 陈旧探针会在其他线程继续调用 execute，因此不用 Mockito 打桩。
     */
    private static final class ScriptedDiagnosticService extends SystemDiagnosticService {

        private volatile List<DiagnosticPlan.Probe> probes = List.of();

        private ScriptedDiagnosticService() {
            super(null, null, null, null, null, null, null, null, null);
        }

        @Override
        public DiagnosticPlan plan(SystemDiagnosticRequest request) {
            return new DiagnosticPlan("https://zfile.example.com", "https://zfile.example.com", probes);
        }

        @Override
        public DiagnosticItemResult execute(DiagnosticPlan.Probe probe) {
            return probe.action().get();
        }

    }

    private SystemDiagnosticResult awaitFinishedCount(String taskId, int expectedCount) {
        return await(taskId, snapshot -> snapshot.getFinishedCount() >= expectedCount);
    }

    private SystemDiagnosticResult awaitTerminal(String taskId) {
        return await(taskId, snapshot -> snapshot.getTaskStatus() != DiagnosticTaskStatus.RUNNING);
    }

    private SystemDiagnosticResult await(String taskId, Predicate<SystemDiagnosticResult> condition) {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(AWAIT_TIMEOUT_MS);
        SystemDiagnosticResult snapshot = taskService.progress(taskId);
        while (!condition.test(snapshot) && System.nanoTime() < deadline) {
            try {
                TimeUnit.MILLISECONDS.sleep(10);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError("等待诊断任务状态时被中断", e);
            }
            snapshot = taskService.progress(taskId);
        }
        if (condition.test(snapshot)) {
            return snapshot;
        }
        throw new AssertionError("等待诊断任务状态超时, 最后一次快照: " + snapshot);
    }

}