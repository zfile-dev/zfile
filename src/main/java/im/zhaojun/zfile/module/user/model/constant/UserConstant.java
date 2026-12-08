package im.zhaojun.zfile.module.user.model.constant;

import java.util.Set;

public class UserConstant {

    public static final Integer NEW_USER_TEMPLATE_ID = 0;

    public static final Integer ADMIN_ID = 1;

    public static final Integer ANONYMOUS_ID = 2;

    public static final Integer LDAP_USER_TEMPLATE_ID = -1;

    /**
     * 不计入业务用户统计的虚拟用户 ID.
     */
    public static final Set<Integer> VIRTUAL_USER_IDS = Set.of(
            NEW_USER_TEMPLATE_ID, ANONYMOUS_ID, LDAP_USER_TEMPLATE_ID);

    /**
     * 判断用户 ID 是否代表匿名访问。未登录时上下文中的用户 ID 为 null，与匿名用户 ID 同样视为匿名。
     *
     * @param   userId
     *          用户 ID
     * @return  是否为匿名访问
     */
    public static boolean isAnonymousUserId(Integer userId) {
        return userId == null || ANONYMOUS_ID.equals(userId);
    }

}