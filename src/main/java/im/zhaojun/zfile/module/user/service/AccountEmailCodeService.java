package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.module.config.service.SystemConfigLoader;
import im.zhaojun.zfile.module.mail.model.enums.MailTemplateType;
import im.zhaojun.zfile.module.registration.service.EmailCodeEngine;
import im.zhaojun.zfile.module.user.mapper.AccountEmailCodeMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.enums.AccountEmailCodePurpose;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.Date;

/**
 * 账号邮箱验证码服务，验证主体为用户和验证目的，规则见 {@link EmailCodeEngine}。
 */
@Service
public class AccountEmailCodeService {

    @Resource
    private AccountEmailCodeMapper accountEmailCodeMapper;

    @Resource
    private EmailCodeEngine emailCodeEngine;

    @Resource
    private SystemConfigLoader systemConfigLoader;

    private final EmailCodeEngine.Store<Subject> store = new EmailCodeEngine.Store<>() {

        @Override
        public EmailCodeEngine.Record find(Subject key) {
            return accountEmailCodeMapper.find(key.purpose(), key.userId());
        }

        @Override
        public void upsertPending(Subject key, String email, String requestToken, String codeHash, String codeSalt,
                                  Date expiresAt, String requestIp, Date sentAt) {
            accountEmailCodeMapper.upsertPending(key.purpose(), key.userId(), email, requestToken, codeHash, codeSalt,
                    expiresAt, requestIp, sentAt);
        }

        @Override
        public int activate(Subject key, String requestToken) {
            return accountEmailCodeMapper.activate(key.purpose(), key.userId(), requestToken);
        }

        @Override
        public void invalidate(Subject key, String requestToken) {
            accountEmailCodeMapper.invalidate(key.purpose(), key.userId(), requestToken);
        }

        @Override
        public void incrementAttempt(Integer id, String requestToken, int maxAttempts) {
            accountEmailCodeMapper.incrementAttempt(id, requestToken, maxAttempts);
        }

        @Override
        public int consume(Integer id, String requestToken, Date consumedAt) {
            return accountEmailCodeMapper.consume(id, requestToken, consumedAt);
        }

        @Override
        public int countRecentByIp(String requestIp, Date since) {
            return accountEmailCodeMapper.countRecentByIp(requestIp, since);
        }

    };

    /**
     * 发送账号邮箱验证码。
     *
     * @param   user
     *          目标用户
     * @param   email
     *          收件邮箱
     * @param   purpose
     *          验证目的
     * @param   requestIp
     *          请求 IP
     */
    public void send(User user, String email, AccountEmailCodePurpose purpose, String requestIp) {
        emailCodeEngine.send(store, new Subject(purpose, user.getId()), email, templateType(purpose), requestIp,
                systemConfigLoader.loadSystemConfig());
    }

    /**
     * 校验账号邮箱验证码，见 {@link EmailCodeEngine#verify}。
     *
     * @param   userId
     *          用户 ID
     * @param   email
     *          验证邮箱
     * @param   purpose
     *          验证目的
     * @param   code
     *          用户输入的验证码
     * @return  绑定本次发送的校验结果
     */
    public EmailCodeEngine.VerifiedCode verify(Integer userId, String email, AccountEmailCodePurpose purpose,
                                               String code) {
        return emailCodeEngine.verify(store, new Subject(purpose, userId), email, code);
    }

    /**
     * 原子消费已校验的账号邮箱验证码。
     *
     * @param   verifiedCode
     *          {@link #verify} 返回的校验结果
     */
    public void consume(EmailCodeEngine.VerifiedCode verifiedCode) {
        emailCodeEngine.consume(store, verifiedCode);
    }

    private MailTemplateType templateType(AccountEmailCodePurpose purpose) {
        return switch (purpose) {
            case BIND_EMAIL -> MailTemplateType.EMAIL_BIND_CODE;
            case RESET_PASSWORD -> MailTemplateType.PASSWORD_RESET_CODE;
            case LOGIN -> MailTemplateType.LOGIN_CODE;
        };
    }

    private record Subject(AccountEmailCodePurpose purpose, Integer userId) {

    }

}