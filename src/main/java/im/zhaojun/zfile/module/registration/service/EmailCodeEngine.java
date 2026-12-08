package im.zhaojun.zfile.module.registration.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.mail.model.enums.MailTemplateType;
import im.zhaojun.zfile.module.mail.service.MailDeliveryService;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.Objects;

/**
 * 邮箱验证码的发送、校验与消费规则，注册邮箱验证码和账号邮箱验证码共用。
 *
 * <p>发送前按重发间隔和请求 IP 每小时上限限流；记录先以待激活状态保存，邮件发送成功后凭本次请求令牌激活，
 * 发送失败则作废。校验在事务外进行并立即记录错误次数，达到 {@link VerificationCodeHasher#MAX_ATTEMPTS} 后作废；
 * 校验结果由写入业务数据的事务原子消费，期间验证码被重新发送、消费或作废时消费失败。
 * 两种验证码分表存储，由 {@link Store} 按验证主体定位记录。
 */
@Component
public class EmailCodeEngine {

    @Resource
    private VerificationCodeHasher verificationCodeHasher;

    @Resource
    private MailDeliveryService mailDeliveryService;

    @Resource
    private RegistrationConfigService registrationConfigService;

    /**
     * 生成验证码并发送到邮箱。
     *
     * @param   store
     *          验证码存储
     * @param   key
     *          验证主体
     * @param   email
     *          标准化收件邮箱
     * @param   templateType
     *          邮件模板类型
     * @param   requestIp
     *          请求 IP，为空时不按 IP 限流
     * @param   config
     *          系统配置，提供重发间隔和有效期
     */
    public <K> void send(Store<K> store, K key, String email, MailTemplateType templateType, String requestIp,
                         SystemConfigDTO config) {
        int resendSeconds = registrationConfigService.resolveResendSeconds(config);
        Record existing = store.find(key);
        Date now = new Date();
        if (existing != null && existing.getLastSendAt() != null
                && now.getTime() - existing.getLastSendAt().getTime() < resendSeconds * 1000L) {
            throw new BizException(ErrorCode.BIZ_ACCESS_TOO_FREQUENT);
        }
        Date hourAgo = new Date(now.getTime() - 3_600_000L);
        if (StringUtils.isNotBlank(requestIp)
                && store.countRecentByIp(requestIp, hourAgo) >= VerificationCodeHasher.MAX_IP_SENDS_PER_HOUR) {
            throw new BizException(ErrorCode.BIZ_ACCESS_TOO_FREQUENT);
        }

        int expireMinutes = registrationConfigService.resolveExpireMinutes(config);
        String code = VerificationCodeHasher.generateCode();
        String salt = verificationCodeHasher.generateSalt();
        String requestToken = VerificationCodeHasher.generateRequestToken();
        Date expiresAt = new Date(now.getTime() + expireMinutes * 60_000L);
        store.upsertPending(key, email, requestToken, verificationCodeHasher.hash(code, salt), salt,
                expiresAt, requestIp, now);
        try {
            mailDeliveryService.sendCode(email, code, expireMinutes, templateType);
            if (store.activate(key, requestToken) != 1) {
                throw new BizException(ErrorCode.BIZ_EMAIL_CODE_INVALID);
            }
        } catch (RuntimeException e) {
            store.invalidate(key, requestToken);
            throw e;
        }
    }

    /**
     * 校验验证码，验证码错误时记录错误次数后抛出异常。须在事务外调用，校验通过后由调用方在写入业务数据的事务中以
     * {@link #consume} 消费。
     *
     * @param   store
     *          验证码存储
     * @param   key
     *          验证主体
     * @param   email
     *          待验证的标准化邮箱，须与发送验证码时的收件邮箱一致
     * @param   code
     *          用户输入的验证码
     * @return  绑定本次发送的校验结果
     */
    public <K> VerifiedCode verify(Store<K> store, K key, String email, String code) {
        VerificationCodeHasher.requireOutsideTransaction();
        Record record = store.find(key);
        Date now = new Date();
        if (record == null || !Objects.equals(email, record.getEmail())
                || !VerificationCodeHasher.STATUS_ACTIVE.equals(record.getStatus())
                || record.getExpiresAt() == null || !record.getExpiresAt().after(now)
                || record.getAttemptCount() == null || record.getAttemptCount() >= VerificationCodeHasher.MAX_ATTEMPTS) {
            throw new BizException(ErrorCode.BIZ_EMAIL_CODE_INVALID);
        }
        if (!verificationCodeHasher.matches(code, record.getCodeSalt(), record.getCodeHash())) {
            store.incrementAttempt(record.getId(), record.getRequestToken(), VerificationCodeHasher.MAX_ATTEMPTS);
            throw new BizException(ErrorCode.BIZ_EMAIL_CODE_INVALID);
        }
        return new VerifiedCode(record.getId(), record.getRequestToken(), record.getEmail());
    }

    /**
     * 原子消费已校验的验证码。
     *
     * @param   store
     *          验证码存储
     * @param   verifiedCode
     *          {@link #verify} 返回的校验结果
     */
    public void consume(Store<?> store, VerifiedCode verifiedCode) {
        if (store.consume(verifiedCode.id(), verifiedCode.requestToken(), new Date()) != 1) {
            throw new BizException(ErrorCode.BIZ_EMAIL_CODE_INVALID);
        }
    }

    /**
     * 已通过校验的验证码快照，发送标识用于区分复用同一记录 ID 的多次发送。
     */
    public record VerifiedCode(Integer id, String requestToken, String email) {

    }

    /**
     * 验证码记录中参与发送与校验的字段。
     */
    public interface Record {

        Integer getId();

        String getEmail();

        String getRequestToken();

        String getCodeHash();

        String getCodeSalt();

        String getStatus();

        Date getExpiresAt();

        Integer getAttemptCount();

        Date getLastSendAt();

    }

    /**
     * 一种验证码的存储，验证主体在表内唯一，同一主体重新发送时覆盖原记录。
     *
     * @param   <K>
     *          验证主体类型
     */
    public interface Store<K> {

        Record find(K key);

        void upsertPending(K key, String email, String requestToken, String codeHash, String codeSalt,
                           Date expiresAt, String requestIp, Date sentAt);

        int activate(K key, String requestToken);

        void invalidate(K key, String requestToken);

        void incrementAttempt(Integer id, String requestToken, int maxAttempts);

        int consume(Integer id, String requestToken, Date consumedAt);

        int countRecentByIp(String requestIp, Date since);

    }

}