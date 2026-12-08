package im.zhaojun.zfile.core.util;

import org.springframework.beans.factory.DisposableBean;

import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 固定大小的守护线程池执行器，用于隔离慢任务。
 *
 * <p>注册为 Bean 时须声明 {@code destroyMethod = ""} 禁用销毁方法推断，由 {@link DisposableBean} 直接关闭线程池，
 * 避免 Native Image 停机时反射调用 shutdown。线程设为守护线程，未完成的任务不阻塞 JVM 退出。</p>
 *
 * @author zhaojun
 */
public final class DaemonFixedExecutor implements Executor, DisposableBean {

    private final ExecutorService delegate;

    /**
     * 创建执行器.
     *
     * @param   threadNamePrefix
     *          线程名前缀，线程名为 {@code <前缀>-<序号>}
     * @param   poolSize
     *          线程数
     */
    public DaemonFixedExecutor(String threadNamePrefix, int poolSize) {
        AtomicInteger counter = new AtomicInteger(1);
        this.delegate = Executors.newFixedThreadPool(poolSize, runnable -> {
            Thread thread = new Thread(runnable, threadNamePrefix + "-" + counter.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        });
    }

    @Override
    public void execute(Runnable command) {
        delegate.execute(command);
    }

    @Override
    public void destroy() {
        delegate.shutdown();
    }

    /**
     * 判断底层线程池是否已关闭.
     *
     * @return  已关闭返回 true
     */
    public boolean isShutdown() {
        return delegate.isShutdown();
    }

}