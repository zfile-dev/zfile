package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.registration.service.EmailCodeEngine;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.enums.AccountEmailCodePurpose;
import im.zhaojun.zfile.module.user.util.PasswordVerifyUtils;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.Objects;

/**
 * 用户邮箱绑定服务。
 */
@Service
public class AccountEmailService {

    @Resource
    private UserMapper userMapper;

    @Resource
    private UserAccountIdentifierService identifierService;

    @Resource
    private AccountEmailCodeService accountEmailCodeService;

    @Resource
    private AccountEmailTransactionService accountEmailTransactionService;

    @Resource
    private ExternalAccountPolicy externalAccountPolicy;

    /**
     * 向待绑定邮箱发送验证码。
     *
     * @param   userId
     *          当前用户 ID
     * @param   rawEmail
     *          待绑定邮箱
     * @param   requestIp
     *          请求来源 IP
     */
    public void sendBindCode(Integer userId, String rawEmail, String requestIp) {
        User user = requireUser(userId);
        String email = requireBindableEmail(user, rawEmail);
        accountEmailCodeService.send(user, email, AccountEmailCodePurpose.BIND_EMAIL, requestIp);
    }

    /**
     * 验证当前密码与验证码并绑定邮箱。
     *
     * @param   userId
     *          当前用户 ID
     * @param   rawEmail
     *          待绑定邮箱
     * @param   code
     *          邮箱验证码
     * @param   currentPassword
     *          当前密码
     */
    public void bind(Integer userId, String rawEmail, String code, String currentPassword) {
        User user = requireUser(userId);
        String email = requireBindableEmail(user, rawEmail);
        verifyCurrentPassword(user, currentPassword);
        EmailCodeEngine.VerifiedCode verifiedCode = accountEmailCodeService.verify(userId, email, AccountEmailCodePurpose.BIND_EMAIL, code);
        accountEmailTransactionService.bind(userId, email, user.getPassword(), verifiedCode);
    }

    public void unbind(Integer userId, String email, String currentPassword) {
        User user = requireUser(userId);
        externalAccountPolicy.requireLocallyManaged(userId);
        verifyCurrentPassword(user, currentPassword);
        accountEmailTransactionService.unbind(userId, email, user.getPassword());
    }

    private void verifyCurrentPassword(User user, String currentPassword) {
        if (StringUtils.isNotBlank(user.getPassword())
                && (StringUtils.isBlank(currentPassword)
                || !PasswordVerifyUtils.verify(user.getPassword(), user.getSalt(), currentPassword))) {
            throw new BizException(ErrorCode.BIZ_OLD_PASSWORD_ERROR);
        }
    }

    private User requireUser(Integer userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.BIZ_USER_NOT_EXIST);
        }
        return user;
    }

    /**
     * 校验用户可由本系统管理邮箱，且目标邮箱尚未验证、未被其他账号占用。
     *
     * @return  规范化后的目标邮箱
     */
    private String requireBindableEmail(User user, String rawEmail) {
        externalAccountPolicy.requireLocallyManaged(user.getId());
        String email = identifierService.normalizeEmail(rawEmail);
        if (Objects.equals(email, user.getEmail()) && Boolean.TRUE.equals(user.getEmailVerified())) {
            throw new BizException(ErrorCode.BIZ_CONFLICT, "目标邮箱已是当前绑定邮箱，无需重复验证");
        }
        identifierService.validateAvailable(user.getUsername(), email, user.getId());
        return email;
    }

}