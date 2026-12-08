package im.zhaojun.zfile.module.user.constant;

/**
 * 会话相关常量
 */
public final class SessionConstant {

    private SessionConstant() {}

    /** 永不过期标识 */
    public static final int SESSION_NEVER_EXPIRE = -1;

    /** 仅本次会话标识 */
    public static final int SESSION_CURRENT_ONLY = 0;

    /** 仅本次会话在服务端的有效期：24 小时（秒）。 */
    public static final long SESSION_CURRENT_ONLY_TIMEOUT_SECONDS = 86400L;

    /** 分钟转秒乘数 */
    public static final long SECONDS_PER_MINUTE = 60L;

}