package im.zhaojun.zfile.core.util;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * 线程安全的延迟初始化包装类。
 *
 * @param   <T>
 *          延迟初始化的对象类型
 *
 * @author  zhaojun
 */
public class Lazy<T> {

    /**
     * 延迟初始化的值，使用 volatile 保证可见性
     */
    private volatile T value;

    /**
     * 延迟初始化时使用的值提供者。
     */
    private final Supplier<T> supplier;

    /**
     * 创建延迟初始化包装器
     *
     * @param   supplier
     *          值的提供者，不能为 null
     */
    public Lazy(Supplier<T> supplier) {
        this.supplier = Objects.requireNonNull(supplier, "supplier 不能为空");
    }

    /**
     * 获取缓存值，未初始化时在锁内调用 supplier；supplier 返回 null 或初始化失败时，下次调用会重新初始化。
     *
     * @return  初始化后的值
     */
    public T get() {
        T result = value;
        if (result == null) {
            synchronized (this) {
                result = value;
                if (result == null) {
                    value = result = supplier.get();
                }
            }
        }
        return result;
    }

}