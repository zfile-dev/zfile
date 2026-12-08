package im.zhaojun.zfile.module.registration.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigLoader;
import im.zhaojun.zfile.module.registration.model.request.RegisterUserRequest;
import im.zhaojun.zfile.module.registration.model.result.RegisterUserResult;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.service.PasswordPolicyService;
import im.zhaojun.zfile.module.user.service.UserAccountIdentifierService;
import im.zhaojun.zfile.module.user.service.UserLicensePolicy;
import im.zhaojun.zfile.module.user.service.UserRootDirectoryService;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

/**
 * 用户自主注册服务。
 */
@Service
public class RegistrationService {

    @Resource
    private SystemConfigLoader systemConfigLoader;

    @Resource
    private RegistrationConfigService registrationConfigService;

    @Resource
    private RegistrationEmailCodeService registrationEmailCodeService;

    @Resource
    private RegistrationTransactionService registrationTransactionService;

    @Resource
    private UserMapper userMapper;

    @Resource
    private PasswordPolicyService passwordPolicyService;

    @Resource
    private UserAccountIdentifierService userAccountIdentifierService;

    @Resource
    private UserRootDirectoryService userRootDirectoryService;

    @Resource
    private UserLicensePolicy userLicensePolicy;

    /**
     * 校验注册请求并创建用户，注册事务提交后创建用户目录。
     *
     * @param   request
     *          注册请求
     * @param   requestIp
     *          请求 IP
     * @return  注册结果，含用户目录创建失败的存储源
     */
    public RegisterUserResult register(RegisterUserRequest request, String requestIp) {
        SystemConfigDTO config = systemConfigLoader.loadSystemConfig();
        registrationConfigService.requireRegistrationAvailable(config, request.getEntry());
        String username = request.getUsername().trim();
        String email = userAccountIdentifierService.normalizeEmail(request.getEmail());
        if (!request.getPassword().equals(request.getConfirmPassword())) {
            throw new BizException(ErrorCode.BIZ_PASSWORD_NOT_SAME);
        }
        if (userMapper.countByUsername(username, null) > 0) {
            throw new BizException(ErrorCode.BIZ_REGISTRATION_USERNAME_EXIST);
        }
        userAccountIdentifierService.validateAvailable(username, email, null);
        userLicensePolicy.checkCanCreateUser();
        EmailCodeEngine.VerifiedCode verifiedCode = null;
        if (Boolean.TRUE.equals(config.getRegistrationEmailVerificationEnabled())) {
            if (StringUtils.isBlank(email) || StringUtils.isBlank(request.getEmailCode())) {
                throw new BizException(ErrorCode.BIZ_REGISTRATION_EMAIL_REQUIRED);
            }
            verifiedCode = registrationEmailCodeService.verify(email, request.getEmailCode().trim());
        }
        PasswordPolicyService.PreparedPassword prepared = passwordPolicyService.prepare(new User(), request.getPassword());
        RegisterUserResult result = registrationTransactionService.register(request, requestIp, verifiedCode, prepared);
        result.setRootDirectoryFailures(userRootDirectoryService.initializeTemplateRootDirectories(result.getUserId()));
        return result;
    }

}