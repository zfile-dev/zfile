package im.zhaojun.zfile.module.monitor.config;

import im.zhaojun.zfile.core.util.DaemonFixedExecutor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.Executor;

/**
 * 健康探测专用线程池，与请求线程和定时调度线程隔离。
 *
 * @author zhaojun
 */
@Configuration
public class ProbeExecutorConfig {

    /**
     * 仅 Docker 元数据探测使用该线程池，探测本身有超时限制且调用频率低，2 个线程足够。
     */
    private static final int PROBE_THREAD_POOL_SIZE = 2;

    /**
     * 构造健康探测执行器.
     *
     * @return  独立的守护线程池
     */
    @Bean(name = "probeExecutor", destroyMethod = "")
    public Executor probeExecutor() {
        return new DaemonFixedExecutor("probe", PROBE_THREAD_POOL_SIZE);
    }

}