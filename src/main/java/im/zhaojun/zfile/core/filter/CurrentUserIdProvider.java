package im.zhaojun.zfile.core.filter;

/**
 * 当前请求用户 ID 提供者, 由用户模块提供实现, 供 core 层基础设施(如日志 MDC)获取当前用户标识.
 *
 * @author zhaojun
 */
public interface CurrentUserIdProvider {

    /**
     * 获取当前请求对应的用户 ID.
     *
     * @return  当前用户 ID
     */
    Integer getCurrentUserId();

}