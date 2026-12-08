package im.zhaojun.zfile.module.sso.util;

import im.zhaojun.zfile.core.util.StringUtils;

/**
 * SSO 外部账号邮箱脱敏工具.
 *
 * @author zhaojun
 */
public final class SsoEmailMaskUtils {

    private SsoEmailMaskUtils() {
    }

    /**
     * 保留邮箱首字符和 {@code @} 及其后的域名，其余替换为 {@code ***}；不含 {@code @} 或以 {@code @} 开头时整体替换为 {@code ***}.
     *
     * @param   email
     *          原始邮箱
     * @return  脱敏后的邮箱，原始邮箱为空时返回 null
     */
    public static String maskEmail(String email) {
        if (StringUtils.isBlank(email)) {
            return null;
        }
        int atIndex = email.indexOf('@');
        if (atIndex <= 0) {
            return "***";
        }
        return email.charAt(0) + "***" + email.substring(atIndex);
    }

}