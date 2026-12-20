package im.zhaojun.zfile.module.user.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.registration.service.EmailCodeEngine;
import im.zhaojun.zfile.module.user.constant.LoginType;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.service.login.LoginPolicy;
import jakarta.annotation.Resource;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 邮箱重置密码事务服务。
 */
@Service
public class PasswordResetTransactionService {

    @Resource
    private UserMapper userMapper;

    @Resource
    private AccountEmailCodeService accountEmailCodeService;

    @Resource
    private PasswordPolicyService passwordPolicyService;

    @Resource
    private AuditLogService auditLogService;

    @Resource
    private ExternalAccountPolicy externalAccountPolicy;

    /**
     * 消费已校验的验证码并写入事务外准备的新密码。
     *
     * @param   userId
     *          目标用户 ID
     * @param   verifiedCode
     *          已校验的验证码及本次发送信息
     * @param   prepared
     *          准备写入的密码
     * @return  重置密码的用户 ID
     */
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(cacheNames = UserService.USER_CACHE_KEY, allEntries = true)
    public Integer reset(Integer userId, EmailCodeEngine.VerifiedCode verifiedCode,
                         PasswordPolicyService.PreparedPassword prepared) {
        User current = userMapper.selectById(userId);
        requireResettable(current);
        if (!current.getEmail().equals(verifiedCode.email())) {
            throw new BizException(ErrorCode.BIZ_EMAIL_CODE_INVALID);
        }
        accountEmailCodeService.consume(verifiedCode);
        passwordPolicyService.apply(current, prepared);
        // 写入时再限定邮箱，防止支持并发写入的数据库在读取用户后发生换绑。
        int updated = userMapper.update(null, Wrappers.<User>lambdaUpdate()
                .eq(User::getId, userId)
                .eq(User::getEmail, verifiedCode.email())
                .eq(User::getEmailVerified, true)
                .eq(User::getEnable, true)
                .set(User::getPassword, current.getPassword())
                .set(User::getSalt, current.getSalt())
                .set(User::getPasswordUpdateTime, current.getPasswordUpdateTime())
                .set(User::getPasswordHistory, current.getPasswordHistory()));
        if (updated != 1) {
            throw new BizException(ErrorCode.BIZ_EMAIL_CODE_INVALID);
        }
        auditLogService.success(AuditLogActionEnum.USER_UPDATE, "USER", current.getId(), current.getUsername(),
                "用户通过邮箱重置密码");
        return current.getId();
    }

    /**
     * 校验用户可通过邮箱重置密码：账号启用且已验证邮箱，并且不由外部目录管理。
     *
     * @param   user
     *          目标用户
     */
    public void requireResettable(User user) {
        if (!User.isEnabled(user) || !LoginPolicy.allows(user.getLoginPolicy(), LoginType.PASSWORD)
                || !Boolean.TRUE.equals(user.getEmailVerified()) || user.getEmail() == null) {
            throw new BizException(ErrorCode.BIZ_EMAIL_CODE_INVALID);
        }
        externalAccountPolicy.requireLocallyManaged(user.getId());
    }

}