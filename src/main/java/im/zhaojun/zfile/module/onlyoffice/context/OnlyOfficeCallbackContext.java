package im.zhaojun.zfile.module.onlyoffice.context;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * OnlyOffice Document Server 回调不携带用户会话；回调处理线程通过 ThreadLocal 保存文件所属用户的 ID 与根目录，
 * 供权限校验和路径拼接读取。未设置时 {@link #getUserId()}、{@link #getBasePath()} 返回 null。
 *
 * @author zhaojun
 */
public class OnlyOfficeCallbackContext {

    private static final ThreadLocal<CallbackInfo> CONTEXT = new ThreadLocal<>();

    @Getter
    @AllArgsConstructor
    public static class CallbackInfo {

        private Integer userId;

        private String basePath;

    }

    public static void set(Integer userId, String basePath) {
        CONTEXT.set(new CallbackInfo(userId, basePath));
    }

    public static boolean isCallbackContext() {
        return CONTEXT.get() != null;
    }

    public static Integer getUserId() {
        CallbackInfo info = CONTEXT.get();
        return info != null ? info.userId : null;
    }

    public static String getBasePath() {
        CallbackInfo info = CONTEXT.get();
        return info != null ? info.basePath : null;
    }

    /**
     * 清理当前线程的回调上下文
     * 必须在回调处理结束后调用，防止内存泄漏
     */
    public static void clear() {
        CONTEXT.remove();
    }

}