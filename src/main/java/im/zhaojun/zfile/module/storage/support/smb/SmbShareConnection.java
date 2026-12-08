package im.zhaojun.zfile.module.storage.support.smb;

import com.hierynomus.mserref.NtStatus;
import com.hierynomus.mssmb2.SMBApiException;
import com.hierynomus.protocol.transport.TransportException;
import com.hierynomus.smbj.SMBClient;
import com.hierynomus.smbj.SmbConfig;
import com.hierynomus.smbj.auth.AuthenticationContext;
import com.hierynomus.smbj.connection.Connection;
import com.hierynomus.smbj.session.SMB2GuestSigningRequiredException;
import com.hierynomus.smbj.session.Session;
import com.hierynomus.smbj.share.DiskShare;
import com.hierynomus.smbj.share.Share;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.module.storage.model.param.SmbParam;
import lombok.extern.slf4j.Slf4j;

import java.io.Closeable;
import java.io.IOException;
import java.util.Set;
import java.util.function.Supplier;

/**
 * 一个 SMB 存储源到指定共享的连接，按需建立并在失效后重建。
 *
 * <p>SMB2/3 在单个 TCP 连接上并发处理请求，所以每个存储源只持有一组 Connection、Session 和 DiskShare，
 * 不使用连接池。服务器断开空闲连接或会话过期后，下一次取用时重建。</p>
 *
 * <p>每次建立连接都使用新的 SMBClient：SMBClient 按主机名记录首次连接到的服务器 GUID，之后 GUID 不同时拒绝连接，
 * 而 Windows 重启 Server 服务、主机名或 IP 改指向另一台服务器都会改变 GUID，沿用旧 SMBClient 将无法再重连。</p>
 *
 * @author zhaojun
 */
@Slf4j
public class SmbShareConnection implements Closeable {

    /**
     * 表示服务器因会话失效拒绝了请求的状态码，被拒绝的请求未执行。
     */
    private static final Set<NtStatus> SESSION_INVALID_STATUSES =
            Set.of(NtStatus.STATUS_NETWORK_SESSION_EXPIRED, NtStatus.STATUS_USER_SESSION_DELETED);

    private static final Set<NtStatus> AUTH_FAILED_STATUSES = Set.of(
            NtStatus.STATUS_LOGON_FAILURE,
            NtStatus.STATUS_ACCOUNT_DISABLED,
            NtStatus.STATUS_PASSWORD_EXPIRED,
            NtStatus.STATUS_LOGON_TYPE_NOT_GRANTED);

    private final SmbParam param;

    private final Supplier<SMBClient> clientFactory;

    private SMBClient client;

    private Session session;

    private DiskShare share;

    public SmbShareConnection(SmbParam param) {
        this(param, () -> new SMBClient(buildConfig(param)));
    }

    SmbShareConnection(SmbParam param, Supplier<SMBClient> clientFactory) {
        this.param = param;
        this.clientFactory = clientFactory;
    }

    /**
     * 超时沿用 smbj 默认值：连接超时 5 秒；单次请求 60 秒，单个读写请求可达 1 MB 级别，低速链路上需要较长等待。
     * <p>
     * 关闭目录租约：开启时 smbj 列目录后保留目录句柄用于缓存列表，服务器授予目录租约（如 Samba 4.22）时，
     * 删除子目录只会标记为待删除，直到缓存句柄关闭，随后删除父目录返回 STATUS_DIRECTORY_NOT_EMPTY。
     */
    private static SmbConfig buildConfig(SmbParam param) {
        return SmbConfig.builder()
                .withSigningRequired(param.isRequireSigning())
                .withEncryptData(param.isRequireEncryption())
                .withDfsEnabled(false)
                .withDirectoryLeasingEnabled(false)
                .build();
    }

    /**
     * 取得可用的共享，连接、会话或共享已失效时先重建。不重放任何业务请求。
     *
     * @return  已连接的共享
     */
    public synchronized DiskShare share() {
        if (share != null && share.isConnected() && session.getConnection().isConnected()) {
            return share;
        }
        closeSession();
        share = connect();
        return share;
    }

    /**
     * 执行一次操作的第一个 SMB 请求。请求被服务器以会话失效状态拒绝时，重建会话并重放一次。
     *
     * <p>被拒绝的请求未在服务器执行，且第一个请求之前操作没有副作用，所以写请求也可以重放。只能用于操作的第一个请求：
     * {@code request} 要么只发出一个请求，要么只发出读请求；它返回的文件句柄等后续步骤不在重放范围内，失败直接上抛。</p>
     *
     * @param   request
     *          第一个请求
     * @return  请求结果
     */
    public <T> T firstRequest(SmbRequest<T> request) throws IOException {
        DiskShare current = share();
        try {
            return request.execute(current);
        } catch (SMBApiException e) {
            if (!SESSION_INVALID_STATUSES.contains(e.getStatus())) {
                throw e;
            }
            log.info("SMB 会话已失效，重建后重放请求: {}:{}/{}, 状态码: {}", param.getHost(), param.getPort(), param.getShareName(), e.getStatus());
            invalidate(current);
            return request.execute(share());
        }
    }

    private synchronized void invalidate(DiskShare stale) {
        if (share == stale) {
            closeSession();
        }
    }

    private DiskShare connect() {
        client = clientFactory.get();
        Connection connection;
        try {
            connection = client.connect(param.getHost(), param.getPort());
        } catch (IOException e) {
            throw new SystemException("连接 SMB 服务器失败: " + param.getHost() + ":" + param.getPort() + ", " + e.getMessage(), e);
        }

        Session newSession;
        try {
            newSession = connection.authenticate(authenticationContext());
        } catch (SMB2GuestSigningRequiredException e) {
            throw new BizException(ErrorCode.BIZ_SMB_PARAM_INVALID, "访客认证不能与「要求签名」同时使用：服务器以访客身份登录的会话不签名", e);
        } catch (SMBApiException e) {
            if (AUTH_FAILED_STATUSES.contains(e.getStatus())) {
                throw new BizException(ErrorCode.BIZ_SMB_AUTH_FAILED, ErrorCode.BIZ_SMB_AUTH_FAILED.getMessage() + "，状态码: " + e.getStatus(), e);
            }
            throw e;
        }

        try {
            if (param.isRequireEncryption()) {
                requireEncryption(newSession);
            }
            Share connectedShare = connectShare(newSession);
            if (!(connectedShare instanceof DiskShare diskShare)) {
                closeQuietly(connectedShare);
                throw new BizException(ErrorCode.BIZ_SMB_SHARE_NOT_FOUND, "共享「" + param.getShareName() + "」不是文件共享");
            }
            session = newSession;
            return diskShare;
        } catch (RuntimeException e) {
            closeQuietly(newSession);
            throw e;
        }
    }

    /**
     * 以 smbj 实际发送请求时的判断为准：服务器为会话设置了加密标志，或协商到 SMB 3.x 加密密钥且客户端要求加密。
     * 只看会话标志会把「服务器未强制、但按客户端要求加密」的会话误判为未加密。
     */
    private static void requireEncryption(Session newSession) {
        try {
            if (!newSession.shouldEncryptData()) {
                throw new BizException(ErrorCode.BIZ_SMB_ENCRYPTION_UNAVAILABLE);
            }
        } catch (TransportException e) {
            throw new BizException(ErrorCode.BIZ_SMB_ENCRYPTION_UNAVAILABLE, ErrorCode.BIZ_SMB_ENCRYPTION_UNAVAILABLE.getMessage() + ": " + e.getMessage(), e);
        }
    }

    private Share connectShare(Session newSession) {
        try {
            return newSession.connectShare(param.getShareName());
        } catch (SMBApiException e) {
            if (e.getStatus() == NtStatus.STATUS_BAD_NETWORK_NAME) {
                throw new BizException(ErrorCode.BIZ_SMB_SHARE_NOT_FOUND, "SMB 共享「" + param.getShareName() + "」不存在", e);
            }
            // 匿名或访客会话登录成功、但共享不允许该身份访问时，服务器在连接共享这一步拒绝
            if (e.getStatus() == NtStatus.STATUS_ACCESS_DENIED) {
                throw new BizException(ErrorCode.BIZ_SMB_ACCESS_DENIED, "SMB 服务器拒绝当前身份访问共享「" + param.getShareName() + "」，请检查认证方式和共享权限", e);
            }
            throw e;
        }
    }

    private AuthenticationContext authenticationContext() {
        return switch (param.getAuthType()) {
            case SmbParam.AUTH_TYPE_GUEST -> AuthenticationContext.guest();
            case SmbParam.AUTH_TYPE_ANONYMOUS -> AuthenticationContext.anonymous();
            default -> new AuthenticationContext(param.getUsername(),
                    param.getPassword() == null ? new char[0] : param.getPassword().toCharArray(),
                    param.getAuthDomain());
        };
    }

    private void closeSession() {
        closeQuietly(share);
        closeQuietly(session);
        closeQuietly(client);
        share = null;
        session = null;
        client = null;
    }

    private static void closeQuietly(AutoCloseable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (Exception e) {
            log.debug("关闭 SMB 资源失败", e);
        }
    }

    @Override
    public synchronized void close() {
        closeSession();
    }

    /**
     * 第一个 SMB 请求。
     */
    @FunctionalInterface
    public interface SmbRequest<T> {

        T execute(DiskShare share) throws IOException;

    }

}