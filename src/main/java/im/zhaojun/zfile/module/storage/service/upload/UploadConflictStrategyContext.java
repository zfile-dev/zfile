package im.zhaojun.zfile.module.storage.service.upload;

import im.zhaojun.zfile.module.storage.model.enums.UploadConflictStrategyEnum;

/**
 * 通过线程上下文向存储实现传递上传、复制、移动和重命名的目标冲突策略。
 *
 * @author zhaojun
 */
public class UploadConflictStrategyContext {

    private static final ThreadLocal<UploadConflictStrategyEnum> CURRENT = new ThreadLocal<>();

    private UploadConflictStrategyContext() {
    }

    /**
     * 在当前线程绑定冲突策略, 返回的 {@link Scope} 关闭时自动恢复上一个值, 须配合 try-with-resources 使用.
     *
     * @param   strategy
     *          冲突策略, 为空按覆盖处理
     * @return  作用域句柄
     */
    public static Scope use(UploadConflictStrategyEnum strategy) {
        UploadConflictStrategyEnum previous = CURRENT.get();
        CURRENT.set(strategy == null ? UploadConflictStrategyEnum.OVERWRITE : strategy);
        return new Scope(previous);
    }

    /**
     * 获取当前线程的冲突策略, 未绑定时返回覆盖.
     *
     * @return  当前冲突策略
     */
    public static UploadConflictStrategyEnum current() {
        UploadConflictStrategyEnum strategy = CURRENT.get();
        return strategy == null ? UploadConflictStrategyEnum.OVERWRITE : strategy;
    }

    /**
     * 当前策略是否要求条件写入(目标不存在才写入).
     *
     * @return  非覆盖策略时为 true
     */
    public static boolean requiresConditionalCreate() {
        return current().requiresConditionalCreate();
    }

    /**
     * 策略绑定作用域, 关闭时恢复上一个值.
     */
    public static class Scope implements AutoCloseable {

        private final UploadConflictStrategyEnum previous;

        private boolean closed;

        private Scope(UploadConflictStrategyEnum previous) {
            this.previous = previous;
        }

        @Override
        public void close() {
            if (closed) {
                return;
            }
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
            closed = true;
        }

    }

}