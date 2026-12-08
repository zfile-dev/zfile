package im.zhaojun.zfile.module.user.constant;

/**
 * 登录方式标识。
 *
 * @author zhaojun
 */
public final class LoginType {

    /**
     * 用户名密码登录.
     */
    public static final String PASSWORD = "password";

    /**
     * Passkey（WebAuthn）登录.
     */
    public static final String PASSKEY = "passkey";

    /**
     * 单点登录（SSO）.
     */
    public static final String SSO = "sso";

    public static final String EMAIL = "email";

    private LoginType() {
    }

}