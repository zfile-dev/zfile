package im.zhaojun.zfile.module.diagnostic.config;

import im.zhaojun.zfile.core.util.DaemonFixedExecutor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.Executor;

/**
 * 一键诊断专用线程池配置。
 *
 * <p>诊断会同时访问数据库、存储源和第三方服务，使用独立线程池隔离慢探针。</p>
 *
 * @author zhaojun
 */
@Configuration
public class DiagnosticExecutorConfig {

    private static final int MIN_THREAD_POOL_SIZE = 4;

    private static final int MAX_THREAD_POOL_SIZE = 8;

    /**
     * 构造系统诊断执行器。
     *
     * @return  系统诊断执行器
     */
    @Bean(name = "diagnosticExecutor", destroyMethod = "")
    public Executor diagnosticExecutor() {
        int poolSize = Math.clamp(Runtime.getRuntime().availableProcessors(),
                MIN_THREAD_POOL_SIZE, MAX_THREAD_POOL_SIZE);
        return new DaemonFixedExecutor("diagnostic", poolSize);
    }

}