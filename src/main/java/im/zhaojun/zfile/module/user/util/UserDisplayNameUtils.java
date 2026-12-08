package im.zhaojun.zfile.module.user.util;

import im.zhaojun.zfile.core.util.StringUtils;

import java.util.Objects;

/**
 * 用户显示名工具类。
 *
 * @author zhaojun
 */
public final class UserDisplayNameUtils {

    private UserDisplayNameUtils() {
    }

    /**
     * 解析用户显示名：昵称与用户名都为空返回占位符；昵称为空或与用户名相同返回用户名；
     * 用户名为空返回昵称；否则返回 "昵称(用户名)"。
     *
     * @param   username
     *          用户名
     * @param   nickname
     *          昵称
     * @return  用于列表/导出展示的显示名
     */
    public static String resolveDisplayName(String username, String nickname) {
        if (StringUtils.isEmpty(username) && StringUtils.isEmpty(nickname)) {
            return "-";
        }
        if (StringUtils.isEmpty(nickname) || Objects.equals(nickname, username)) {
            return username;
        }
        if (StringUtils.isEmpty(username)) {
            return nickname;
        }
        return nickname + "(" + username + ")";
    }

}