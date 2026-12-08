package im.zhaojun.zfile.module.registration.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigLoader;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.registration.model.request.RegisterUserRequest;
import im.zhaojun.zfile.module.registration.model.result.RegisterUserResult;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.service.PasswordPolicyService;
import im.zhaojun.zfile.module.user.service.UserAccountIdentifierService;
import im.zhaojun.zfile.module.user.service.UserCommandService;
import jakarta.annotation.Resource;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/**
 * 用户注册数据库事务。
 */
@Service
public class RegistrationTransactionService {

    @Resource
    private SystemConfigLoader systemConfigLoader;

    @Resource
    private RegistrationEmailCodeService registrationEmailCodeService;

    @Resource
    private RegistrationInviteService registrationInviteService;

    @Resource
    private UserCommandService userCommandService;

    @Resource
    private PasswordPolicyService passwordPolicyService;

    @Resource
    private UserAccountIdentifierService userAccountIdentifierService;

    @Resource
    private AuditLogService auditLogService;

    /**
     * 消费已校验的注册凭证并创建用户，由 {@link RegistrationService} 校验后调用。用户名与邮箱的唯一性由数据库唯一索引保证。
     *
     * @param   request
     *          注册请求
     * @param   requestIp
     *          请求 IP
     * @param   verifiedCode
     *          已校验的邮箱验证码，未开启邮箱验证时为 null
     * @param   prepared
     *          准备写入的密码
     * @return  注册结果
     */
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(cacheNames = "user", allEntries = true)
    public RegisterUserResult register(RegisterUserRequest request, String requestIp,
                                       EmailCodeEngine.VerifiedCode verifiedCode,
                                       PasswordPolicyService.PreparedPassword prepared) {
        SystemConfigDTO config = systemConfigLoader.loadSystemConfig();
        String username = request.getUsername().trim();
        String email = userAccountIdentifierService.normalizeEmail(request.getEmail());
        boolean emailVerified = verifiedCode != null;
        if (emailVerified) {
            registrationEmailCodeService.consume(verifiedCode);
        }

        User user = new User();
        user.setUsername(username);
        user.setNickname(StringUtils.isBlank(request.getNickname()) ? username : request.getNickname().trim());
        user.setEmail(email);
        user.setEmailVerified(emailVerified);
        passwordPolicyService.apply(user, prepared);
        userCommandService.insertFromTemplate(UserConstant.NEW_USER_TEMPLATE_ID, user);

        if (Boolean.TRUE.equals(config.getRegistrationInviteRequired())) {
            if (StringUtils.isBlank(request.getInviteCode())) {
                throw new BizException(ErrorCode.BIZ_REGISTRATION_INVITE_REQUIRED);
            }
            registrationInviteService.consume(request.getInviteCode(), user.getId(), email, requestIp);
        }
        auditLogService.success(AuditLogActionEnum.USER_CREATE, "USER", user.getId(), username,
                "用户自主注册", Map.of("emailVerified", emailVerified,
                        "inviteRequired", Boolean.TRUE.equals(config.getRegistrationInviteRequired())));
        return new RegisterUserResult(user.getId(), username);
    }

}