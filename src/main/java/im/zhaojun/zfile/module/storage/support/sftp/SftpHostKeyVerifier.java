package im.zhaojun.zfile.module.storage.support.sftp;

import com.jcraft.jsch.HostKey;
import com.jcraft.jsch.HostKeyRepository;
import com.jcraft.jsch.UserInfo;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.StringUtils;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

/**
 * 一个 SFTP 存储源的主机密钥校验：首次连接成功后记录服务器主机密钥，之后的连接密钥不一致时拒绝。
 *
 * <p>同一存储源的连接池并发建立连接，共用一个实例。每个 SSH 会话通过 {@link #newSessionCheck()} 取得独立的检查对象，
 * 握手时比对密钥，握手和认证都成功后由 {@link #confirm(SessionCheck)} 记录首次出现的密钥，认证失败的连接不会留下记录。</p>
 *
 * @author zhaojun
 */
@Slf4j
public class SftpHostKeyVerifier {

    /**
     * RSA 密钥对应多种签名算法，其他密钥类型的算法名与类型相同。
     */
    private static final List<String> RSA_ALGORITHMS = List.of("rsa-sha2-512", "rsa-sha2-256", "ssh-rsa");

    private final String hostPort;

    private final Consumer<String> recorder;

    private SftpHostKey trusted;

    /**
     * @param   host
     *          服务器主机
     * @param   port
     *          服务器端口
     * @param   recorded
     *          已保存的记录，可为空；主机或端口与当前不同的记录视为没有记录
     * @param   recorder
     *          首次记录密钥时调用，参数为 {@link SftpHostKey#format()}
     * @throws  BizException
     *          已保存的记录格式不正确
     */
    public SftpHostKeyVerifier(String host, int port, String recorded, Consumer<String> recorder) {
        this.hostPort = SftpHostKey.hostPort(host, port);
        this.recorder = recorder;
        if (StringUtils.isNotBlank(recorded)) {
            SftpHostKey parsed = SftpHostKey.parse(recorded);
            this.trusted = parsed.hostPort().equals(hostPort) ? parsed : null;
        }
    }

    public synchronized SftpHostKey trusted() {
        return trusted;
    }

    public SessionCheck newSessionCheck() {
        return new SessionCheck();
    }

    /**
     * 把已记录密钥类型对应的算法排到最前，避免 JSch 默认算法顺序变化后服务器改用另一种类型的密钥，被误判为密钥变化。
     *
     * @param   defaultAlgorithms
     *          JSch 默认的 server_host_key 配置，逗号分隔
     * @return  调整顺序后的算法列表
     */
    public String preferredAlgorithms(String defaultAlgorithms) {
        SftpHostKey current = trusted();
        if (current == null) {
            return defaultAlgorithms;
        }
        List<String> preferred = "ssh-rsa".equals(current.type()) ? RSA_ALGORITHMS : List.of(current.type());
        List<String> algorithms = new ArrayList<>(Arrays.asList(defaultAlgorithms.split(",")));
        List<String> ordered = new ArrayList<>(algorithms.stream().filter(preferred::contains).toList());
        algorithms.removeAll(ordered);
        ordered.addAll(algorithms);
        return String.join(",", ordered);
    }

    /**
     * 会话握手和认证成功后调用：尚未记录时记录该会话看到的密钥。
     *
     * @throws  BizException
     *          并发连接中另一个连接已记录了不同的密钥
     */
    public void confirm(SessionCheck check) {
        SftpHostKey presented = check.presented;
        if (presented == null) {
            return;
        }
        synchronized (this) {
            if (trusted != null) {
                if (!trusted.sameKey(presented)) {
                    throw changed(trusted, presented);
                }
                return;
            }
            trusted = presented;
        }
        log.info("已记录 SFTP 服务器主机密钥: {}", presented.format());
        recorder.accept(presented.format());
    }

    /**
     * 会话因主机密钥不一致被拒绝时，生成包含两个指纹的业务异常；其他原因失败时返回 null。
     */
    public BizException mismatchException(SessionCheck check) {
        return check.mismatch == null ? null : changed(check.expected, check.mismatch);
    }

    private static BizException changed(SftpHostKey expected, SftpHostKey presented) {
        return new BizException(ErrorCode.BIZ_SFTP_HOST_KEY_CHANGED, ErrorCode.BIZ_SFTP_HOST_KEY_CHANGED.getMessage()
                + "。已记录: " + expected.type() + " " + expected.fingerprint()
                + "，服务器当前: " + presented.type() + " " + presented.fingerprint()
                + "。确认服务器密钥已更换（如重装系统、重建容器）时，在存储源设置中清空「主机密钥」并保存，下次连接重新记录");
    }

    /**
     * 单个 SSH 会话的主机密钥检查，作为该会话的 {@link HostKeyRepository}。
     */
    public final class SessionCheck implements HostKeyRepository {

        private SftpHostKey presented;

        private SftpHostKey expected;

        private SftpHostKey mismatch;

        private SessionCheck() {
        }

        @Override
        public int check(String host, byte[] key) {
            SftpHostKey current = SftpHostKey.of(hostPort, key);
            SftpHostKey known = trusted();
            if (known != null && !known.sameKey(current)) {
                expected = known;
                mismatch = current;
                return CHANGED;
            }
            presented = current;
            return OK;
        }

        @Override
        public void add(HostKey hostkey, UserInfo ui) {
        }

        @Override
        public void remove(String host, String type) {
        }

        @Override
        public void remove(String host, String type, byte[] key) {
        }

        @Override
        public String getKnownHostsRepositoryID() {
            return "zfile-sftp-host-key";
        }

        @Override
        public HostKey[] getHostKey() {
            return new HostKey[0];
        }

        @Override
        public HostKey[] getHostKey(String host, String type) {
            return new HostKey[0];
        }

    }

}