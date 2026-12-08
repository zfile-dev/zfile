package im.zhaojun.zfile.core.config.spring;

import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskDecorator;
import org.springframework.scheduling.annotation.AsyncConfigurer;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionHandler;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * 异步任务配置
 *
 * @author zhaojun
 */
@Slf4j
@Configuration
@EnableAsync
public class AsyncConfig implements AsyncConfigurer {

    /**
     * MDC 透传 TaskDecorator，所有自定义异步线程池共用，确保 traceId 等上下文不丢失。
     *
     * @return  TaskDecorator 实例
     */
    @Bean
    public TaskDecorator mdcTaskDecorator() {
        return runnable -> {
            Map<String, String> contextMap = MDC.getCopyOfContextMap();
            return () -> {
                Map<String, String> previous = MDC.getCopyOfContextMap();
                try {
                    if (contextMap == null) {
                        MDC.clear();
                    } else {
                        MDC.setContextMap(contextMap);
                    }
                    runnable.run();
                } finally {
                    if (previous == null) {
                        MDC.clear();
                    } else {
                        MDC.setContextMap(previous);
                    }
                }
            };
        };
    }

    /**
     * 配置异步任务线程池，饱和时由调用线程执行。
     */
    @Override
    public Executor getAsyncExecutor() {
        ThreadPoolTaskExecutor executor = newExecutor(2, 5, 100, "async-",
                new ThreadPoolExecutor.CallerRunsPolicy(), 60);
        log.info("异步任务线程池初始化完成");
        return executor;
    }

    /**
     * 审计日志线程池运行中饱和时，由提交线程同步执行任务，避免直接丢弃审计事件。
     *
     * @return  审计日志异步线程池
     */
    @Bean(name = "auditLogExecutor")
    public Executor auditLogExecutor() {
        ThreadPoolTaskExecutor executor = newExecutor(2, 4, 2000, "audit-log-",
                new ThreadPoolExecutor.CallerRunsPolicy(), 60);
        log.info("审计日志异步线程池初始化完成");
        return executor;
    }

    /**
     * 创建透传 MDC 的有界线程池，空闲线程 60 秒回收；同包的其他线程池配置复用。
     *
     * @param   awaitTerminationSeconds
     *          关闭时等待已提交任务完成的秒数，0 表示关闭时不等待
     */
    ThreadPoolTaskExecutor newExecutor(int corePoolSize, int maxPoolSize, int queueCapacity,
                                               String threadNamePrefix, RejectedExecutionHandler rejectedHandler,
                                               int awaitTerminationSeconds) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(corePoolSize);
        executor.setMaxPoolSize(maxPoolSize);
        executor.setQueueCapacity(queueCapacity);
        executor.setKeepAliveSeconds(60);
        executor.setThreadNamePrefix(threadNamePrefix);
        executor.setTaskDecorator(mdcTaskDecorator());
        executor.setRejectedExecutionHandler(rejectedHandler);
        executor.setWaitForTasksToCompleteOnShutdown(awaitTerminationSeconds > 0);
        executor.setAwaitTerminationSeconds(awaitTerminationSeconds);
        executor.initialize();
        return executor;
    }

}