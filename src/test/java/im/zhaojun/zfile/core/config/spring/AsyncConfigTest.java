package im.zhaojun.zfile.core.config.spring;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link AsyncConfig} 单元测试，验证 {@code auditLogExecutor} Bean 队列满时的
 * {@link ThreadPoolExecutor.CallerRunsPolicy} 拒绝策略。
 *
 * @author zhaojun
 */
@DisplayName("AsyncConfig 配置参数测试")
class AsyncConfigTest {

    @Test
    @DisplayName("auditLogExecutor 队列满时由调用线程执行")
    void auditLogExecutor_shouldUseCallerRunsPolicy() {
        AsyncConfig config = new AsyncConfig();

        Executor executor = config.auditLogExecutor();

        assertThat(executor).isInstanceOf(ThreadPoolTaskExecutor.class);

        ThreadPoolTaskExecutor poolTaskExecutor = (ThreadPoolTaskExecutor) executor;
        ThreadPoolExecutor underlying = poolTaskExecutor.getThreadPoolExecutor();
        assertThat(underlying.getRejectedExecutionHandler())
                .isInstanceOf(ThreadPoolExecutor.CallerRunsPolicy.class);

        poolTaskExecutor.shutdown();
    }

}