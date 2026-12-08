package im.zhaojun.zfile.module.registration.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigLoader;
import im.zhaojun.zfile.module.mail.model.enums.MailTemplateType;
import im.zhaojun.zfile.module.registration.mapper.RegistrationEmailCodeMapper;
import im.zhaojun.zfile.module.user.service.UserAccountIdentifierService;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.Date;

/**
 * 注册邮箱验证码服务，验证主体为注册邮箱，规则见 {@link EmailCodeEngine}。
 */
@Service
public class RegistrationEmailCodeService {

    @Resource
    private RegistrationEmailCodeMapper registrationEmailCodeMapper;

    @Resource
    private EmailCodeEngine emailCodeEngine;

    @Resource
    private RegistrationConfigService registrationConfigService;

    @Resource
    private SystemConfigLoader systemConfigLoader;

    @Resource
    private UserAccountIdentifierService userAccountIdentifierService;

    private final EmailCodeEngine.Store<String> store = new EmailCodeEngine.Store<>() {

        @Override
        public EmailCodeEngine.Record find(String email) {
            return registrationEmailCodeMapper.findByEmail(email);
        }

        @Override
        public void upsertPending(String key, String email, String requestToken, String codeHash, String codeSalt,
                                  Date expiresAt, String requestIp, Date sentAt) {
            registrationEmailCodeMapper.upsertPending(email, requestToken, codeHash, codeSalt, expiresAt, requestIp,
                    sentAt);
        }

        @Override
        public int activate(String email, String requestToken) {
            return registrationEmailCodeMapper.activate(email, requestToken);
        }

        @Override
        public void invalidate(String email, String requestToken) {
            registrationEmailCodeMapper.invalidate(email, requestToken);
        }

        @Override
        public void incrementAttempt(Integer id, String requestToken, int maxAttempts) {
            registrationEmailCodeMapper.incrementAttempt(id, requestToken, maxAttempts);
        }

        @Override
        public int consume(Integer id, String requestToken, Date consumedAt) {
            return registrationEmailCodeMapper.consume(id, requestToken, consumedAt);
        }

        @Override
        public int countRecentByIp(String requestIp, Date since) {
            return registrationEmailCodeMapper.countRecentByIp(requestIp, since);
        }

    };

    /**
     * 发送注册邮箱验证码。注册未开放、未开启邮箱验证或邮箱已被占用时拒绝。
     *
     * @param   rawEmail
     *          收件邮箱
     * @param   requestIp
     *          请求 IP
     * @param   entry
     *          安全登录入口
     */
    public void sendCode(String rawEmail, String requestIp, String entry) {
        String email = userAccountIdentifierService.normalizeEmail(rawEmail);
        SystemConfigDTO config = systemConfigLoader.loadSystemConfig();
        registrationConfigService.requireRegistrationAvailable(config, entry);
        if (!Boolean.TRUE.equals(config.getRegistrationEmailVerificationEnabled())) {
            throw new BizException(ErrorCode.BIZ_REGISTRATION_EMAIL_REQUIRED);
        }
        userAccountIdentifierService.validateAvailable(null, email, null);
        emailCodeEngine.send(store, email, email, MailTemplateType.REGISTER_CODE, requestIp, config);
    }

    /**
     * 校验注册邮箱验证码，见 {@link EmailCodeEngine#verify}。
     *
     * @param   rawEmail
     *          注册邮箱
     * @param   code
     *          用户输入的验证码
     * @return  绑定本次发送的校验结果
     */
    public EmailCodeEngine.VerifiedCode verify(String rawEmail, String code) {
        String email = userAccountIdentifierService.normalizeEmail(rawEmail);
        return emailCodeEngine.verify(store, email, email, code);
    }

    /**
     * 原子消费已校验的注册邮箱验证码。
     *
     * @param   verifiedCode
     *          {@link #verify} 返回的校验结果
     */
    public void consume(EmailCodeEngine.VerifiedCode verifiedCode) {
        emailCodeEngine.consume(store, verifiedCode);
    }

}