package im.zhaojun.zfile.module.share.context;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.concurrent.Callable;

/**
 * 线程级分享访问上下文：分享访问期间保存分享 key、分享根路径、分享者 ID 等，
 * 让文件操作改用分享根路径而不是当前登录用户的基础路径。
 *
 * @author zhaojun
 */
public final class ShareAccessContext {

    private static final ThreadLocal<ShareAccessInfo> CONTEXT = new ThreadLocal<>();

    private ShareAccessContext() {
    }

    /**
     * 分享访问信息
     */
    @Getter
    @AllArgsConstructor
    public static class ShareAccessInfo {

        private String shareBasePath;

        private String shareKey;

        private Integer shareUserId;

        private boolean ignoreFolderPassword;

    }

    /**
     * 设置分享访问上下文（带分享者用户ID）
     *
     * @param shareKey      分享链接 key
     * @param shareBasePath 分享的基础路径
     * @param shareUserId   分享者用户ID
     */
    public static void setShareAccess(String shareKey, String shareBasePath, Integer shareUserId) {
        setShareAccess(shareKey, shareBasePath, shareUserId, false);
    }

    /**
     * 设置分享访问上下文（带分享者用户ID 与「是否忽略文件夹密码」flag）.
     *
     * @param   shareKey
     *          分享链接 key
     *
     * @param   shareBasePath
     *          分享的基础路径
     *
     * @param   shareUserId
     *          分享者用户ID
     *
     * @param   ignoreFolderPassword
     *          该分享是否跳过文件夹密码校验
     */
    public static void setShareAccess(String shareKey, String shareBasePath,
                                      Integer shareUserId, boolean ignoreFolderPassword) {
        CONTEXT.set(new ShareAccessInfo(shareBasePath, shareKey, shareUserId, ignoreFolderPassword));
    }

    public static <T> T withShare(String key, String path, Integer userId, boolean ignorePassword,
                                  Callable<T> action) throws Exception {
        ShareAccessInfo previous = CONTEXT.get();
        setShareAccess(key, path, userId, ignorePassword);
        try {
            return action.call();
        } finally {
            if (previous == null) {
                clear();
            } else {
                CONTEXT.set(previous);
            }
        }
    }

    /**
     * 检查当前是否为分享访问
     *
     * @return 是否为分享访问
     */
    public static boolean isShareAccess() {
        return CONTEXT.get() != null;
    }

    /**
     * 获取分享的基础路径
     *
     * @return 分享基础路径，如果不是分享访问则返回 null
     */
    public static String getShareBasePath() {
        ShareAccessInfo info = CONTEXT.get();
        return info != null ? info.shareBasePath : null;
    }

    /**
     * 获取分享链接 key
     *
     * @return 分享链接 key，如果不是分享访问则返回 null
     */
    public static String getShareKey() {
        ShareAccessInfo info = CONTEXT.get();
        return info != null ? info.shareKey : null;
    }

    /**
     * 获取分享者用户ID
     *
     * @return 分享者用户ID，如果不是分享访问则返回 null
     */
    public static Integer getShareUserId() {
        ShareAccessInfo info = CONTEXT.get();
        return info != null ? info.shareUserId : null;
    }

    /**
     * 当前分享是否配置为忽略文件夹密码.
     *
     * @return  该分享是否跳过文件夹密码校验；非分享访问时返回 false
     */
    public static boolean isShareIgnoreFolderPassword() {
        ShareAccessInfo info = CONTEXT.get();
        return info != null && info.ignoreFolderPassword;
    }

    /**
     * 清理当前线程的分享访问上下文
     * 必须在分享访问结束后调用，防止内存泄漏
     */
    public static void clear() {
        CONTEXT.remove();
    }

}