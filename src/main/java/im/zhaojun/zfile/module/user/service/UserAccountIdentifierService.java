package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Objects;

/**
 * 用户名与邮箱登录标识服务。
 */
@Service
public class UserAccountIdentifierService {

    @Resource
    private UserMapper userMapper;

    /**
     * 按用户名或已验证邮箱解析用户。
     *
     * @param   identifier
     *          用户输入的登录标识
     * @return  唯一匹配用户，不存在或历史数据存在歧义时返回 null
     */
    public User resolveLoginUser(String identifier) {
        if (StringUtils.isBlank(identifier)) {
            return null;
        }
        String value = identifier.trim();
        Integer usernameUserId = userMapper.findIdByUsername(value);
        Integer emailUserId = userMapper.findIdByVerifiedEmail(normalizeEmail(value));
        if (usernameUserId != null && emailUserId != null && !Objects.equals(usernameUserId, emailUserId)) {
            return null;
        }
        Integer userId = usernameUserId != null ? usernameUserId : emailUserId;
        return userId == null ? null : userMapper.selectById(userId);
    }

    /**
     * 校验用户名、邮箱在两个登录标识命名空间中均无冲突。
     *
     * @param   username
     *          用户名
     * @param   email
     *          邮箱
     * @param   ignoreUserId
     *          编辑时忽略的用户 ID
     */
    public void validateAvailable(String username, String email, Integer ignoreUserId) {
        String normalizedUsername = username == null ? null : username.trim();
        String normalizedEmail = normalizeEmail(email);
        if (StringUtils.isNotBlank(normalizedUsername)
                && userMapper.countByUsername(normalizedUsername, ignoreUserId) > 0) {
            throw new BizException(ErrorCode.BIZ_USER_EXIST);
        }
        if (normalizedEmail != null && userMapper.countByEmail(normalizedEmail, ignoreUserId) > 0) {
            throw new BizException(ErrorCode.BIZ_REGISTRATION_EMAIL_EXIST);
        }
        if (StringUtils.isNotBlank(normalizedUsername)
                && userMapper.countByEmail(normalizeEmail(normalizedUsername), ignoreUserId) > 0) {
            throw new BizException(ErrorCode.BIZ_ACCOUNT_IDENTIFIER_CONFLICT);
        }
        if (normalizedEmail != null && userMapper.countByUsername(normalizedEmail, ignoreUserId) > 0) {
            throw new BizException(ErrorCode.BIZ_ACCOUNT_IDENTIFIER_CONFLICT);
        }
    }

    /**
     * 标准化邮箱。
     *
     * @param   email
     *          原始邮箱
     * @return  标准化邮箱
     */
    public String normalizeEmail(String email) {
        return StringUtils.isBlank(email) ? null : email.trim().toLowerCase(Locale.ROOT);
    }

}