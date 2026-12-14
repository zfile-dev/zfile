package im.zhaojun.zfile.core.util.crypto;

import cn.hutool.core.util.HexUtil;
import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.symmetric.SymmetricAlgorithm;
import cn.hutool.crypto.symmetric.SymmetricCrypto;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 基于系统 AES hex key 的 HMAC-SHA256 签名、签名校验与 AES 实例缓存。
 *
 * <p>HMAC 以 key 的 UTF-8 字节为密钥，输出小写十六进制；调用方需要派生密钥（加前缀）或截断签名时自行处理，
 * 截断后的签名用 {@link #constantTimeEquals} 比较。AES 实例按 hex key 缓存，key 更换后旧实例保留，
 * 旧 key 加密的内容不会因此解密失败。</p>
 *
 * @author zhaojun
 */
public final class SystemKeySigner {

    private static final Map<String, SymmetricCrypto> AES_CACHE = new ConcurrentHashMap<>();

    private SystemKeySigner() {
    }

    /**
     * 计算 HMAC-SHA256 签名.
     *
     * @param   key
     *          HMAC 密钥
     * @param   content
     *          待签名内容
     * @return  小写十六进制签名
     */
    public static String hmacSha256Hex(String key, String content) {
        return SecureUtil.hmacSha256(key.getBytes(StandardCharsets.UTF_8)).digestHex(content);
    }

    /**
     * 常量时间校验 HMAC-SHA256 签名.
     *
     * @param   key
     *          HMAC 密钥
     * @param   content
     *          被签名内容
     * @param   expectedHex
     *          待校验的十六进制签名，为 null 时返回 false
     * @return  签名是否匹配
     */
    public static boolean verifyHmac(String key, String content, String expectedHex) {
        return constantTimeEquals(hmacSha256Hex(key, content), expectedHex);
    }

    /**
     * 常量时间比较两个签名串，任一为 null 时返回 false.
     *
     * @param   expected
     *          期望值
     * @param   actual
     *          实际值
     * @return  是否相等
     */
    public static boolean constantTimeEquals(String expected, String actual) {
        if (expected == null || actual == null) {
            return false;
        }
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 返回按 hex key 缓存的 AES 实例.
     *
     * @param   aesHexKey
     *          十六进制 AES 密钥
     * @return  同一 key 始终返回同一实例
     */
    public static SymmetricCrypto aes(String aesHexKey) {
        return AES_CACHE.computeIfAbsent(aesHexKey, SystemKeySigner::newAes);
    }

    /** 批量签发链接时每批独占一个实例，避免并发请求在同一把加密锁上逐文件排队。 */
    public static SymmetricCrypto newAes(String aesHexKey) {
        return new SymmetricCrypto(SymmetricAlgorithm.AES, HexUtil.decodeHex(aesHexKey));
    }

}