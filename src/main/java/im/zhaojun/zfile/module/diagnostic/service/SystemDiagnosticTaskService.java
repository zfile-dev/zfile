package im.zhaojun.zfile.module.diagnostic.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.filter.CurrentUserIdProvider;
import im.zhaojun.zfile.module.diagnostic.model.enums.DiagnosticItemState;
import im.zhaojun.zfile.module.diagnostic.model.enums.DiagnosticStatus;
import im.zhaojun.zfile.module.diagnostic.model.enums.DiagnosticTaskStatus;
import im.zhaojun.zfile.module.diagnostic.model.request.SystemDiagnosticRequest;
import im.zhaojun.zfile.module.diagnostic.model.request.SystemDiagnosticRetryRequest;
import im.zhaojun.zfile.module.diagnostic.model.result.DiagnosticItemResult;
import im.zhaojun.zfile.module.diagnostic.model.result.SystemDiagnosticResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * 异步执行系统诊断任务，并维护可查询的逐项进度。
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class SystemDiagnosticTaskService {

    /** 单项探针从真正开始执行起的最长等待时间。 */
    private static final long PROBE_TIMEOUT_SECONDS = 20;

    /** 客户端租约，超过该时间没有查询进度则认为页面已关闭。 */
    private static final Duration CLIENT_LEASE = Duration.ofSeconds(30);

    /** 单个任务最多执行 5 分钟，避免等待挂起的探针。 */
    private static final Duration MAX_EXECUTION_TIME = Duration.ofMinutes(5);

    /**
     * 任务结束后的保留时长，需覆盖两种场景：前端重新打开弹窗取回上次结果；管理员按异常项修改配置后回来重试。
     * 过期后任务被清理，无法再重试。
     */
    private static final Duration TERMINAL_RETENTION = Duration.ofMinutes(30);

    private final Map<String, DiagnosticTask> taskMap = new ConcurrentHashMap<>();

    private final SystemDiagnosticService systemDiagnosticService;

    private final CurrentUserIdProvider currentUserIdProvider;

    private final Executor diagnosticExecutor;

    public SystemDiagnosticTaskService(SystemDiagnosticService systemDiagnosticService,
                                       CurrentUserIdProvider currentUserIdProvider,
                                       @Qualifier("diagnosticExecutor") Executor diagnosticExecutor) {
        this.systemDiagnosticService = systemDiagnosticService;
        this.currentUserIdProvider = currentUserIdProvider;
        this.diagnosticExecutor = diagnosticExecutor;
    }

    /**
     * 创建系统诊断任务并立即返回诊断项清单。
     *
     * <p>同一管理员重复发起时会先停止上一个未结束的任务，避免页面异常关闭后遗留探针继续访问存储源。</p>
     *
     * @param   request
     *          诊断请求
     * @return  仅含占位诊断项的初始快照
     */
    public SystemDiagnosticResult start(SystemDiagnosticRequest request) {
        DiagnosticTask task = createTask(request);
        return task.snapshot(true);
    }

    /**
     * 查询诊断任务进度，并续期客户端租约。
     *
     * @param   taskId
     *          任务 ID
     * @return  当前诊断快照
     */
    public SystemDiagnosticResult progress(String taskId) {
        cleanupExpiredTasks();
        return getOwnedTask(taskId).snapshot(true);
    }

    /**
     * 停止诊断任务，未结束的诊断项标记为已跳过。
     *
     * @param   taskId
     *          任务 ID
     * @return  停止后的诊断快照
     */
    public SystemDiagnosticResult cancel(String taskId) {
        DiagnosticTask task = getOwnedTask(taskId);
        task.cancel("已手动停止检测");
        return task.snapshot(false);
    }

    /**
     * 按最新配置重新编排并重试指定诊断项，其余诊断项的结论保持不变。
     *
     * @param   request
     *          重试请求
     * @return  重试提交后的诊断快照
     */
    public SystemDiagnosticResult retry(SystemDiagnosticRetryRequest request) {
        DiagnosticTask task = getOwnedTask(request.getTaskId());
        List<String> keys = request.getKeys();
        if (keys == null || keys.isEmpty() || task.isRunning()) {
            return task.snapshot(true);
        }

        SystemDiagnosticRequest planRequest = new SystemDiagnosticRequest();
        planRequest.setBrowserOrigin(task.browserOrigin);
        Map<String, DiagnosticPlan.Probe> probeByKey = new HashMap<>();
        for (DiagnosticPlan.Probe probe : systemDiagnosticService.plan(planRequest).probes()) {
            probeByKey.putIfAbsent(probe.key(), probe);
        }

        List<RetryTarget> targets = task.reopen(new HashSet<>(keys), probeByKey);
        if (targets.isEmpty()) {
            return task.snapshot(true);
        }
        log.info("重试系统诊断项, taskId={}, count={}", task.taskId, targets.size());
        submitTargets(task, targets);
        return task.snapshot(true);
    }

    @Scheduled(fixedDelay = 5000)
    void maintainTasks() {
        long now = System.currentTimeMillis();
        taskMap.values().forEach(task -> task.enforceDeadline(now));
        cleanupExpiredTasks(now);
    }

    private DiagnosticTask createTask(SystemDiagnosticRequest request) {
        cleanupExpiredTasks();
        Integer userId = currentUserIdProvider.getCurrentUserId();
        taskMap.values().stream()
                .filter(existing -> Objects.equals(existing.userId, userId) && existing.isRunning())
                .forEach(existing -> existing.cancel("已被新一轮诊断替换"));

        DiagnosticPlan plan = systemDiagnosticService.plan(request);
        DiagnosticTask task = new DiagnosticTask(UUID.randomUUID().toString(), userId, plan);
        taskMap.put(task.taskId, task);
        submitProbes(task, plan);
        return task;
    }

    private void submitProbes(DiagnosticTask task, DiagnosticPlan plan) {
        List<DiagnosticPlan.Probe> probes = plan.probes();
        List<RetryTarget> targets = new ArrayList<>(probes.size());
        for (int index = 0; index < probes.size(); index++) {
            targets.add(new RetryTarget(index, probes.get(index)));
        }
        submitTargets(task, targets);
    }

    private void submitTargets(DiagnosticTask task, List<RetryTarget> targets) {
        int epoch = task.epoch;
        CompletableFuture<?>[] futures = new CompletableFuture<?>[targets.size()];
        for (int index = 0; index < targets.size(); index++) {
            RetryTarget target = targets.get(index);
            futures[index] = submitProbe(task, target.probe(), target.index(), epoch);
        }
        CompletableFuture.allOf(futures).whenComplete((ignored, throwable) -> task.finishIfRunning(
                DiagnosticTaskStatus.COMPLETED, epoch));
    }

    private CompletableFuture<Void> submitProbe(DiagnosticTask task, DiagnosticPlan.Probe probe, int index,
                                                 int epoch) {
        CompletableFuture<DiagnosticItemResult> probeResult = new CompletableFuture<>();
        try {
            diagnosticExecutor.execute(() -> {
                // 任务已停止或代次已变更时不发起真实探测；仍须写回占位结果，否则聚合 future 无法完成
                if (!task.isActive(epoch)) {
                    probeResult.complete(skippedItem(probe));
                    return;
                }
                task.markRunning(index, epoch);
                // 排队等待线程池的时间不应计入探针超时, 因此在真正开始执行时才启动超时计时
                probeResult.completeOnTimeout(timeoutItem(probe), PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                try {
                    probeResult.complete(systemDiagnosticService.execute(probe));
                } catch (Exception e) {
                    log.error("系统诊断项执行异常, key={}", probe.key(), e);
                    probeResult.complete(failedItem(probe, "检测失败，请查看服务端日志"));
                }
            });
        } catch (RejectedExecutionException e) {
            log.warn("系统诊断项无法提交执行, key={}, reason={}", probe.key(), e.getMessage());
            probeResult.complete(failedItem(probe, "诊断线程池繁忙，请稍后重试"));
        }
        return probeResult.thenAccept(item -> task.complete(index, item, epoch));
    }

    /**
     * 一个待执行的诊断项。
     *
     * @param   index
     *          诊断项在任务中的固定下标
     * @param   probe
     *          待执行的探针
     */
    private record RetryTarget(int index, DiagnosticPlan.Probe probe) {
    }

    private DiagnosticItemResult timeoutItem(DiagnosticPlan.Probe probe) {
        return DiagnosticItemResult.of(probe.key(), probe.category(), probe.name(), DiagnosticStatus.FAILED,
                "诊断超时，请检查目标服务网络或稍后重试", TimeUnit.SECONDS.toMillis(PROBE_TIMEOUT_SECONDS));
    }

    private DiagnosticItemResult failedItem(DiagnosticPlan.Probe probe, String message) {
        return DiagnosticItemResult.of(probe.key(), probe.category(), probe.name(),
                DiagnosticStatus.FAILED, message, 0);
    }

    private DiagnosticItemResult skippedItem(DiagnosticPlan.Probe probe) {
        return DiagnosticItemResult.of(probe.key(), probe.category(), probe.name(),
                DiagnosticStatus.SKIPPED, "诊断已停止", 0);
    }

    private DiagnosticTask getOwnedTask(String taskId) {
        DiagnosticTask task = taskMap.get(taskId);
        if (task == null || !Objects.equals(task.userId, currentUserIdProvider.getCurrentUserId())) {
            throw new BizException(ErrorCode.BIZ_DIAGNOSTIC_TASK_NOT_FOUND);
        }
        return task;
    }

    private void cleanupExpiredTasks() {
        cleanupExpiredTasks(System.currentTimeMillis());
    }

    private void cleanupExpiredTasks(long now) {
        long expireBefore = now - TERMINAL_RETENTION.toMillis();
        taskMap.entrySet().removeIf(entry -> !entry.getValue().isRunning()
                && entry.getValue().finishedAt > 0
                && entry.getValue().finishedAt < expireBefore);
    }

    /**
     * 一次诊断任务的运行时状态。
     *
     * <p>诊断项以固定下标存放在 {@link AtomicReferenceArray} 中，探针线程、取消操作和快照读取通过
     * CAS 竞争同一槽位，保证同一项只会被写入一次结论。</p>
     */
    private static final class DiagnosticTask {

        private final String taskId;

        private final Integer userId;

        private final String effectiveBackendAddress;

        private final String browserOrigin;

        private final AtomicReferenceArray<DiagnosticItemResult> items;

        /**
         * 任务代次，每次重试加 1。探针提交时记录代次，回写结果前比对，不一致则丢弃陈旧结果，
         * 防止上一轮仍在运行的探针覆盖重置后的槽位。
         */
        private volatile int epoch;

        private volatile DiagnosticTaskStatus status = DiagnosticTaskStatus.RUNNING;

        /** 本轮（含重试）的开始时间，重试会重置，使进度计时与执行上限都以本轮为准。 */
        private volatile long startedAt = System.currentTimeMillis();

        private volatile long finishedAt;

        private volatile long lastObservedAt = System.currentTimeMillis();

        private DiagnosticTask(String taskId, Integer userId, DiagnosticPlan plan) {
            this.taskId = taskId;
            this.userId = userId;
            this.effectiveBackendAddress = plan.effectiveBackendAddress();
            this.browserOrigin = plan.browserOrigin();
            this.items = new AtomicReferenceArray<>(plan.probes().size());
            for (int index = 0; index < plan.probes().size(); index++) {
                DiagnosticPlan.Probe probe = plan.probes().get(index);
                items.set(index, DiagnosticItemResult.pending(probe.key(), probe.category(), probe.name()));
            }
        }

        private boolean isRunning() {
            return status == DiagnosticTaskStatus.RUNNING;
        }

        /**
         * 判断指定代次的探针是否仍应继续执行。
         *
         * @param   expectedEpoch
         *          探针提交时记录的代次
         * @return  任务仍在执行且代次未变更
         */
        private boolean isActive(int expectedEpoch) {
            return isRunning() && epoch == expectedEpoch;
        }

        private void markRunning(int index, int expectedEpoch) {
            if (!isActive(expectedEpoch)) {
                return;
            }
            DiagnosticItemResult current = items.get(index);
            if (current.getState() == DiagnosticItemState.PENDING) {
                items.compareAndSet(index, current, current.running());
            }
        }

        private void complete(int index, DiagnosticItemResult item, int expectedEpoch) {
            if (!isActive(expectedEpoch)) {
                return;
            }
            DiagnosticItemResult current = items.get(index);
            if (current.getState() != DiagnosticItemState.FINISHED) {
                items.compareAndSet(index, current, item);
            }
        }

        /**
         * 把指定诊断项重置为待检测并让任务回到执行中。
         *
         * @param   keys
         *          待重试的诊断项标识
         * @param   probeByKey
         *          按最新配置重新编排出的探针
         * @return  需要重新执行的目标；为空表示无事可做
         */
        private synchronized List<RetryTarget> reopen(Set<String> keys,
                                                      Map<String, DiagnosticPlan.Probe> probeByKey) {
            if (isRunning()) {
                return List.of();
            }
            List<RetryTarget> targets = new ArrayList<>();
            List<Integer> vanished = new ArrayList<>();
            for (int index = 0; index < items.length(); index++) {
                DiagnosticItemResult item = items.get(index);
                if (!keys.contains(item.getKey()) || item.getState() != DiagnosticItemState.FINISHED) {
                    continue;
                }
                DiagnosticPlan.Probe probe = probeByKey.get(item.getKey());
                if (probe == null) {
                    vanished.add(index);
                } else {
                    targets.add(new RetryTarget(index, probe));
                }
            }
            if (targets.isEmpty() && vanished.isEmpty()) {
                return List.of();
            }

            epoch++;
            for (RetryTarget target : targets) {
                DiagnosticPlan.Probe probe = target.probe();
                items.set(target.index(),
                        DiagnosticItemResult.pending(probe.key(), probe.category(), probe.name()));
            }
            // 存储源被删除等情况下诊断项已不存在, 直接给出结论, 否则该项会永远停在待检测
            for (int index : vanished) {
                DiagnosticItemResult item = items.get(index);
                items.set(index, DiagnosticItemResult.of(item.getKey(), item.getCategory(), item.getName(),
                        DiagnosticStatus.SKIPPED, "该诊断项已不存在，请重新诊断", 0));
            }
            if (!targets.isEmpty()) {
                status = DiagnosticTaskStatus.RUNNING;
                startedAt = System.currentTimeMillis();
                lastObservedAt = startedAt;
                finishedAt = 0;
            }
            return targets;
        }

        private void cancel(String reason) {
            if (!finishIfRunning(DiagnosticTaskStatus.CANCELLED)) {
                return;
            }
            for (int index = 0; index < items.length(); index++) {
                // 探针线程可能在任务取消前通过状态检查，随后把该项由待检测改为检测中；updateAndGet 遇到这种并发修改会重试，
                // 单次 CAS 失败时该项会停在检测中且没有取消原因
                items.updateAndGet(index, current -> current.getState() == DiagnosticItemState.FINISHED
                        ? current
                        : DiagnosticItemResult.of(current.getKey(), current.getCategory(), current.getName(),
                                DiagnosticStatus.SKIPPED, reason, 0));
            }
        }

        private synchronized boolean finishIfRunning(DiagnosticTaskStatus terminalStatus) {
            if (status != DiagnosticTaskStatus.RUNNING) {
                return false;
            }
            // 先写入完成时间，再通过 volatile 状态发布终态，保证查询到终态时完成时间已可见。
            finishedAt = System.currentTimeMillis();
            status = terminalStatus;
            return true;
        }

        /**
         * 仅在代次未变更时结束任务，避免上一轮的聚合回调把重试中的任务提前判为已完成。
         *
         * @param   terminalStatus
         *          终态
         * @param   expectedEpoch
         *          探针提交时记录的代次
         */
        private synchronized void finishIfRunning(DiagnosticTaskStatus terminalStatus, int expectedEpoch) {
            if (epoch == expectedEpoch) {
                finishIfRunning(terminalStatus);
            }
        }

        private void enforceDeadline(long now) {
            if (!isRunning()) {
                return;
            }
            if (now - lastObservedAt > CLIENT_LEASE.toMillis()) {
                cancel("页面已关闭，诊断已自动停止");
                return;
            }
            if (now - startedAt > MAX_EXECUTION_TIME.toMillis()) {
                cancel("诊断超时，已自动停止");
            }
        }

        private SystemDiagnosticResult snapshot(boolean touchLease) {
            if (touchLease && isRunning()) {
                lastObservedAt = System.currentTimeMillis();
            }
            SystemDiagnosticResult result = new SystemDiagnosticResult();
            result.setTaskId(taskId);
            result.setTaskStatus(status);
            result.setStartedAt(startedAt);
            result.setCheckedAt(finishedAt);
            result.setElapsedMillis(Math.max(0, (finishedAt > 0 ? finishedAt : System.currentTimeMillis()) - startedAt));
            result.setEffectiveBackendAddress(effectiveBackendAddress);
            result.setBrowserOrigin(browserOrigin);
            result.setTotalCount(items.length());

            List<DiagnosticItemResult> snapshotItems = new ArrayList<>(items.length());
            for (int index = 0; index < items.length(); index++) {
                DiagnosticItemResult item = items.get(index);
                snapshotItems.add(item);
                if (item.getState() != DiagnosticItemState.FINISHED) {
                    continue;
                }
                result.setFinishedCount(result.getFinishedCount() + 1);
                switch (item.getStatus()) {
                    case HEALTHY -> result.setHealthyCount(result.getHealthyCount() + 1);
                    case WARNING -> result.setWarningCount(result.getWarningCount() + 1);
                    case FAILED -> result.setFailedCount(result.getFailedCount() + 1);
                    case SKIPPED -> result.setSkippedCount(result.getSkippedCount() + 1);
                }
            }
            result.setItems(snapshotItems);
            result.setStatus(result.getFailedCount() > 0
                    ? DiagnosticStatus.FAILED
                    : result.getWarningCount() > 0 ? DiagnosticStatus.WARNING : DiagnosticStatus.HEALTHY);
            return result;
        }

    }

}