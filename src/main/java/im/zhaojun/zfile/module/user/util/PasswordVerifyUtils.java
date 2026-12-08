package im.zhaojun.zfile.module.user.util;

import cn.hutool.crypto.SecureUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.util.StringUtils;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 用户登录密码的哈希与校验。
 *
 * <p>新密码以 {@code pbkdf2_sha256$迭代次数$盐$摘要} 格式写入 password 列，盐和迭代次数随哈希保存，salt 列写入
 * {@link #NO_SALT}。校验同时兼容两种旧格式：salt 列为空时的 md5(明文)，以及 md5(sha1(明文) + salt)。
 * 旧格式无法离线转换，调用方在密码校验通过后按 {@link #needsRehash} 的结果用明文重新生成哈希。
 *
 * @author zhaojun
 */
public final class PasswordVerifyUtils {

    /**
     * 新格式哈希写入 salt 列的值。使用空串而不是 null，保证 updateById 默认跳过 null 字段时也会清掉旧盐值。
     */
    public static final String NO_SALT = "";

    private static final String PBKDF2_ALGORITHM = "pbkdf2_sha256";

    private static final String DELIMITER = "$";

    private static final int ITERATIONS = 310_000;

    private static final int SALT_BYTES = 16;

    private static final int KEY_BITS = 256;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private PasswordVerifyUtils() {
    }

    /**
     * 生成当前格式的密码哈希。
     *
     * @param   rawPassword
     *          明文密码
     *
     * @return  写入 password 列的哈希
     */
    public static String hash(String rawPassword) {
        byte[] salt = new byte[SALT_BYTES];
        SECURE_RANDOM.nextBytes(salt);
        Base64.Encoder encoder = Base64.getEncoder();
        return String.join(DELIMITER, PBKDF2_ALGORITHM, String.valueOf(ITERATIONS),
                encoder.encodeToString(salt), encoder.encodeToString(pbkdf2(rawPassword, salt, ITERATIONS)));
    }

    /**
     * 校验明文密码与库中哈希是否匹配，支持当前格式和两种旧格式。
     *
     * @param   dbPassword
     *          password 列的值
     *
     * @param   dbSalt
     *          salt 列的值，仅旧格式使用
     *
     * @param   requestPassword
     *          待校验的明文密码
     *
     * @return  是否匹配
     */
    public static boolean verify(String dbPassword, String dbSalt, String requestPassword) {
        if (dbPassword == null || requestPassword == null) {
            return false;
        }
        if (isPbkdf2(dbPassword)) {
            Pbkdf2Hash stored = Pbkdf2Hash.parse(dbPassword);
            return MessageDigest.isEqual(stored.digest(), pbkdf2(requestPassword, stored.salt(), stored.iterations()));
        }
        String legacyHash = StringUtils.isBlank(dbSalt)
                ? SecureUtil.md5(requestPassword)
                : SecureUtil.md5(SecureUtil.sha1(requestPassword) + dbSalt);
        return MessageDigest.isEqual(legacyHash.getBytes(StandardCharsets.UTF_8),
                dbPassword.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 判断已通过校验的哈希是否需要用明文重新生成：旧格式，或迭代次数低于当前值。
     *
     * @param   dbPassword
     *          password 列的值
     *
     * @return  是否需要重新生成
     */
    public static boolean needsRehash(String dbPassword) {
        return !isPbkdf2(dbPassword) || Pbkdf2Hash.parse(dbPassword).iterations() < ITERATIONS;
    }

    private static boolean isPbkdf2(String dbPassword) {
        return dbPassword.startsWith(PBKDF2_ALGORITHM + DELIMITER);
    }

    private static byte[] pbkdf2(String rawPassword, byte[] salt, int iterations) {
        PBEKeySpec spec = new PBEKeySpec(rawPassword.toCharArray(), salt, iterations, KEY_BITS);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new SystemException(ErrorCode.SYSTEM_ERROR.getCode(), "计算密码哈希失败", e);
        } finally {
            spec.clearPassword();
        }
    }

    private record Pbkdf2Hash(int iterations, byte[] salt, byte[] digest) {

        private static Pbkdf2Hash parse(String value) {
            String[] parts = value.split("\\" + DELIMITER, -1);
            if (parts.length != 4) {
                throw new SystemException(ErrorCode.SYSTEM_ERROR.getCode(), "用户密码哈希格式无效");
            }
            try {
                Base64.Decoder decoder = Base64.getDecoder();
                return new Pbkdf2Hash(Integer.parseInt(parts[1]), decoder.decode(parts[2]), decoder.decode(parts[3]));
            } catch (IllegalArgumentException e) {
                throw new SystemException(ErrorCode.SYSTEM_ERROR.getCode(), "用户密码哈希格式无效", e);
            }
        }

    }

}