package im.zhaojun.zfile.core.net.rest.support;

import im.zhaojun.zfile.core.net.rest.manager.RestClientManager;

/**
 * 测试中替换 {@link RestClientSupport} 所用的 {@link RestClientManager}。
 *
 * <p>位于生产类的同一包以访问其包私有替换口；替换对整个 JVM 生效，使用后须关闭还原，
 * 并行执行的测试不得同时替换。</p>
 */
public final class RestClientSupportTestHook {

    private RestClientSupportTestHook() {
    }

    /**
     * 将 {@link RestClientSupport} 指向给定管理器，关闭返回值时还原。
     */
    public static Restore replaceManager(RestClientManager manager) {
        RestClientManager previous = RestClientSupport.swapManager(manager);
        return () -> RestClientSupport.swapManager(previous);
    }

    /**
     * {@link #replaceManager} 的还原句柄。
     */
    @FunctionalInterface
    public interface Restore extends AutoCloseable {

        @Override
        void close();

    }

}