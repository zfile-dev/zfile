package im.zhaojun.zfile.module.registration.service;

import cn.hutool.core.util.HexUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.RandomUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.MessageDigest;

/**
 * 短验证码摘要组件，同时定义注册与账号邮箱验证码共用的发送限制和生成规则。
 */
@Component
public class VerificationCodeHasher {

    /** 单个验证码允许的最大校验失败次数，达到后验证码失效。 */
    public static final int MAX_ATTEMPTS = 5;

    /** 同一请求 IP 每小时最多发送的验证码数量。 */
    public static final int MAX_IP_SENDS_PER_HOUR = 30;

    /** 邮件发送成功后验证码记录的可消费状态，与 Mapper XML 中的状态值一致。 */
    public static final String STATUS_ACTIVE = "ACTIVE";

    private static final int CODE_LENGTH = 6;

    private static final int ITERATIONS = 120000;

    private static final int KEY_LENGTH = 256;

    /**
     * 确认当前不在事务中，校验验证码前调用。验证码错误时记录的错误次数须立即提交：在事务中记录时，次数会随错误导致的回滚
     * 一起撤销，{@link #MAX_ATTEMPTS} 的限制因此失效。
     */
    public static void requireOutsideTransaction() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("验证码须在事务外校验，事务中记录的错误次数会随回滚撤销");
        }
    }

    /**
     * 生成发送给用户的数字验证码。
     *
     * @return  6 位数字验证码
     */
    public static String generateCode() {
        return RandomUtil.randomNumbers(CODE_LENGTH);
    }

    /**
     * 生成待发送记录的请求令牌，邮件发送成功后凭此令牌激活或失败时作废对应记录。
     *
     * @return  32 位十六进制令牌
     */
    public static String generateRequestToken() {
        return IdUtil.simpleUUID();
    }

    /**
     * 生成随机盐。
     *
     * @return  十六进制随机盐
     */
    public String generateSalt() {
        return RandomUtil.randomString("0123456789abcdef", 32);
    }

    /**
     * 计算验证码摘要。
     *
     * @param   code
     *          验证码
     * @param   salt
     *          随机盐
     * @return  十六进制摘要
     */
    public String hash(String code, String salt) {
        try {
            PBEKeySpec spec = new PBEKeySpec(code.toCharArray(), HexUtil.decodeHex(salt), ITERATIONS, KEY_LENGTH);
            byte[] encoded = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            return HexUtil.encodeHexStr(encoded);
        } catch (Exception e) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, e);
        }
    }

    /**
     * 校验验证码摘要。
     *
     * @param   code
     *          待校验验证码
     * @param   salt
     *          随机盐
     * @param   expectedHash
     *          预期摘要
     * @return  是否匹配
     */
    public boolean matches(String code, String salt, String expectedHash) {
        return MessageDigest.isEqual(HexUtil.decodeHex(hash(code, salt)), HexUtil.decodeHex(expectedHash));
    }

}