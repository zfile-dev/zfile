package im.zhaojun.zfile.module.user.service.login;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.sso.model.response.UserSsoProvider;
import im.zhaojun.zfile.module.user.constant.LoginType;
import im.zhaojun.zfile.module.user.model.entity.User;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 用户白名单只存具体应用 ID。来源模板中的 current 在建号时解析，避免应用改名或新增应用扩大授权。
 */
public final class LoginPolicy {

    public static final String INHERIT = "inherit";

    public static final String CURRENT = "current";

    private static final Set<String> LOCAL = Set.of(LoginType.PASSWORD, LoginType.EMAIL, LoginType.PASSKEY);

    private LoginPolicy() {
    }

    public static String provider(int id) {
        return "sso:" + id;
    }

    public static boolean allows(String policy, String method) {
        return policy == null || INHERIT.equals(policy) || Arrays.asList(policy.split(",")).contains(method);
    }

    public static List<String> available(User user, SystemConfigDTO config, int passkeys, List<UserSsoProvider> bindings) {
        List<String> methods = new ArrayList<>();
        String policy = user.getLoginPolicy();
        if (allows(policy, LoginType.PASSWORD) && Boolean.TRUE.equals(config.getPasswordLoginEnable())
                && StringUtils.isNotBlank(user.getPassword())) {
            methods.add(LoginType.PASSWORD);
        }
        if (allows(policy, LoginType.PASSKEY) && Boolean.TRUE.equals(config.getPasskeyEnable()) && passkeys > 0) {
            methods.add(LoginType.PASSKEY);
        }
        if (allows(policy, LoginType.EMAIL) && Boolean.TRUE.equals(config.getEmailLoginEnabled())
                && Boolean.TRUE.equals(user.getEmailVerified()) && StringUtils.isNotBlank(user.getEmail())) {
            methods.add(LoginType.EMAIL);
        }
        for (UserSsoProvider binding : bindings) {
            String method = provider(binding.ssoConfigId());
            if (Boolean.TRUE.equals(binding.enabled()) && allows(policy, method)) {
                methods.add(method);
            }
        }
        return methods;
    }

    public static void require(User user, String method) {
        if (user == null) {
            throw new BizException(ErrorCode.BIZ_LOGIN_ERROR);
        }
        if (!allows(user.getLoginPolicy(), method)) {
            throw new BizException(ErrorCode.BIZ_LOGIN_METHOD_FORBIDDEN);
        }
    }

    public static String resolve(String template, int id) {
        return template == null ? INHERIT : template.replace(CURRENT, provider(id));
    }

    public static Set<Integer> validate(String policy, boolean template) {
        if (INHERIT.equals(policy)) {
            return Set.of();
        }
        if (policy == null || policy.length() > 1000) {
            throw invalid();
        }
        Set<String> seen = new HashSet<>();
        Set<Integer> providers = new HashSet<>();
        for (String key : policy.split(",", -1)) {
            if (!seen.add(key)) {
                throw invalid();
            }
            if (key.matches("sso:[1-9][0-9]{0,8}")) {
                providers.add(Integer.parseInt(key.substring(4)));
            } else if (!LOCAL.contains(key) && !(template && CURRENT.equals(key))) {
                throw invalid();
            }
        }
        if (template && !seen.contains(CURRENT)) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "新用户登录方式必须包含当前单点登录应用");
        }
        return providers;
    }

    private static BizException invalid() {
        return new BizException(ErrorCode.BIZ_BAD_REQUEST, "请选择有效且不重复的登录方式");
    }

}