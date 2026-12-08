package im.zhaojun.zfile.module.user.context;

import java.util.function.Supplier;

/**
 * 后台任务用户上下文。
 *
 * <p>请求线程结束后，Sa-Token 的请求上下文不会自动传播到工作线程。需要以原请求用户身份执行的
 * 内部任务可在受控范围内设置该上下文，使既有权限与用户根路径查询保持一致。</p>
 */
public final class UserExecutionContext {

    private static final ThreadLocal<Integer> USER_ID_HOLDER = new ThreadLocal<>();

    private UserExecutionContext() {
    }

    /**
     * 获取后台任务绑定的用户 ID。
     *
     * @return  用户 ID，未绑定时返回 null
     */
    public static Integer getUserId() {
        return USER_ID_HOLDER.get();
    }

    /**
     * 以指定用户身份执行任务，并在结束后恢复线程原上下文。
     *
     * @param   userId
     *          用户 ID
     * @param   supplier
     *          要执行的任务
     * @return  任务返回值
     * @param   <T>
     *          返回值类型
     */
    public static <T> T runAs(Integer userId, Supplier<T> supplier) {
        Integer previous = USER_ID_HOLDER.get();
        try {
            USER_ID_HOLDER.set(userId);
            return supplier.get();
        } finally {
            if (previous == null) {
                USER_ID_HOLDER.remove();
            } else {
                USER_ID_HOLDER.set(previous);
            }
        }
    }

}