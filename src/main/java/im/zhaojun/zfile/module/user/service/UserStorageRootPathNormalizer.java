package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import org.springframework.stereotype.Component;

import java.util.regex.Matcher;

/**
 * 用户存储源授权根路径规范化器。
 *
 * @author zhaojun
 */
@Component
public class UserStorageRootPathNormalizer {

    /**
     * 校验并规范化用户存储源授权根路径。
     *
     * @param   rootPath
     *          用户存储源授权根路径
     * @return  规范化后的绝对路径
     */
    public String normalize(String rootPath) {
        if (StringUtils.isBlank(rootPath)) {
            throw new BizException(ErrorCode.BIZ_STORAGE_USER_PERMISSION_PARAM_INVALID);
        }

        String normalized = rootPath.trim();
        if (!normalized.startsWith(StringUtils.SLASH)
                || normalized.indexOf('\\') >= 0
                || containsEncodedOctet(normalized)
                || normalized.chars().anyMatch(Character::isISOControl)) {
            throw new BizException(ErrorCode.BIZ_STORAGE_USER_PERMISSION_PARAM_INVALID);
        }

        for (String segment : normalized.split(StringUtils.SLASH)) {
            if (".".equals(segment) || "..".equals(segment)) {
                throw new BizException(ErrorCode.BIZ_STORAGE_USER_PERMISSION_PARAM_INVALID);
            }
        }

        normalized = StringUtils.removeDuplicateSlashesAndTrimEnd(normalized);
        return StringUtils.isEmpty(normalized) ? StringUtils.SLASH : normalized;
    }

    public String normalizeForUser(String rootPath, Integer userId, String username) {
        String normalized = normalize(rootPath);
        if (!normalized.contains("${")) {
            return normalized;
        }
        if (!UserConstant.NEW_USER_TEMPLATE_ID.equals(userId)) {
            throw new BizException(ErrorCode.BIZ_STORAGE_USER_PERMISSION_PARAM_INVALID);
        }
        return validateTemplate(normalized, username);
    }

    /**
     * 校验模板中的变量均受支持，并用用户名试代入验证结果合法。返回值仍保留变量：新用户模板自身的根路径由
     * UserStorageRootPathResolver 在访问时解析，从模板创建的用户在创建时固化为实际路径。
     */
    public String normalizeTemplate(String rootPath, String username) {
        return validateTemplate(normalize(rootPath), username);
    }

    private String validateTemplate(String template, String username) {
        Matcher matcher = UserStorageRootPathResolver.VARIABLE_PATTERN.matcher(template);
        StringBuilder resolved = new StringBuilder();
        while (matcher.find()) {
            String variable = matcher.group(1);
            if (!UserStorageRootPathResolver.VARIABLES.contains(variable)) {
                throw new BizException(ErrorCode.BIZ_STORAGE_USER_PERMISSION_PARAM_INVALID);
            }
            String value = "1";
            if ("username".equals(variable)) {
                if (StringUtils.isBlank(username) || username.contains("/") || username.contains("${")
                        || username.chars().anyMatch(Character::isISOControl)) {
                    throw new BizException(ErrorCode.BIZ_STORAGE_USER_PERMISSION_PARAM_INVALID);
                }
                normalize("/" + username);
                value = username;
            }
            matcher.appendReplacement(resolved, Matcher.quoteReplacement(value));
        }
        matcher.appendTail(resolved);
        if (resolved.indexOf("${") >= 0) {
            throw new BizException(ErrorCode.BIZ_STORAGE_USER_PERMISSION_PARAM_INVALID);
        }
        normalize(resolved.toString());
        return template;
    }

    private boolean containsEncodedOctet(String path) {
        for (int index = 0; index + 2 < path.length(); index++) {
            if (path.charAt(index) == '%'
                    && Character.digit(path.charAt(index + 1), 16) >= 0
                    && Character.digit(path.charAt(index + 2), 16) >= 0) {
                return true;
            }
        }
        return false;
    }

}