package im.zhaojun.zfile.module.storage.support.sftp;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

/**
 * 记录的 SFTP 服务器主机密钥，保存为 {@code [主机]:端口 密钥类型 SHA256:指纹}。
 *
 * <p>指纹与 {@code ssh-keygen -lf} 输出一致，是公钥数据 SHA-256 摘要的无填充 Base64，管理员可以直接与服务器上的结果核对。
 * 记录中带有主机和端口，修改存储源的主机或端口后旧记录不再适用，下次连接重新记录。</p>
 *
 * @param   hostPort
 *          {@code [主机]:端口}
 * @param   type
 *          密钥类型，如 ssh-ed25519
 * @param   fingerprint
 *          {@code SHA256:} 开头的指纹
 * @author zhaojun
 */
public record SftpHostKey(String hostPort, String type, String fingerprint) {

    private static final String FINGERPRINT_PREFIX = "SHA256:";

    /**
     * 根据服务器出示的公钥数据生成记录。
     *
     * @param   hostPort
     *          {@code [主机]:端口}
     * @param   keyBlob
     *          SSH 公钥数据，以长度前缀的密钥类型开头
     * @return  主机密钥记录
     */
    public static SftpHostKey of(String hostPort, byte[] keyBlob) {
        ByteBuffer buffer = ByteBuffer.wrap(keyBlob);
        byte[] typeBytes = new byte[buffer.getInt()];
        buffer.get(typeBytes);
        String type = new String(typeBytes, StandardCharsets.US_ASCII);
        return new SftpHostKey(hostPort, type, FINGERPRINT_PREFIX + Base64.getEncoder().withoutPadding().encodeToString(sha256(keyBlob)));
    }

    /**
     * 解析保存的记录。
     *
     * @param   value
     *          {@link #format()} 生成的文本
     * @return  主机密钥记录
     * @throws  BizException
     *          格式不正确时抛出 {@link ErrorCode#BIZ_SFTP_HOST_KEY_INVALID}
     */
    public static SftpHostKey parse(String value) {
        String[] parts = value.trim().split("\\s+");
        if (parts.length != 3 || !parts[0].startsWith("[") || !parts[0].contains("]:") || !parts[2].startsWith(FINGERPRINT_PREFIX)) {
            throw new BizException(ErrorCode.BIZ_SFTP_HOST_KEY_INVALID,
                    ErrorCode.BIZ_SFTP_HOST_KEY_INVALID.getMessage() + ": " + value);
        }
        return new SftpHostKey(parts[0], parts[1], parts[2]);
    }

    /**
     * 生成 {@code [主机]:端口} 形式的主机标识。
     */
    public static String hostPort(String host, int port) {
        return "[" + host + "]:" + port;
    }

    public String format() {
        return hostPort + " " + type + " " + fingerprint;
    }

    /**
     * 是否为同一个密钥，不比较主机和端口。
     */
    public boolean sameKey(SftpHostKey other) {
        return type.equals(other.type) && fingerprint.equals(other.fingerprint);
    }

    private static byte[] sha256(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

}