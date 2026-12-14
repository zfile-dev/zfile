package im.zhaojun.zfile.module.storage.support.sftp;

import cn.hutool.extra.ssh.Sftp;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.Session;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.constant.StorageSourceConnectionProperties;
import im.zhaojun.zfile.module.storage.support.AbstractPooledClientFactory;
import lombok.extern.slf4j.Slf4j;

import java.util.function.Supplier;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

@Slf4j
public class SFtpClientFactory extends AbstractPooledClientFactory<Sftp> {

    private final Supplier<JSch> clientFactory;

    private final String host;

    private final int port;

    private final String username;

    private final String password;

    private final String privateKey;

    private final String passphrase;

    private final Charset charset;

    private final SftpHostKeyVerifier hostKeyVerifier;

    /**
     * @param   hostKeyVerifier
     *          主机密钥校验，为 null 时不校验
     */
    public SFtpClientFactory(String host, int port, String username, String password, String privateKey, String passphrase,
                             Charset charset, SftpHostKeyVerifier hostKeyVerifier) {
        this(host, port, username, password, privateKey, passphrase, charset, hostKeyVerifier, JSch::new);
    }

    SFtpClientFactory(String host, int port, String username, String password, String privateKey, String passphrase,
                             Charset charset, SftpHostKeyVerifier hostKeyVerifier, Supplier<JSch> clientFactory) {
        this.clientFactory = clientFactory;
        this.host = host;
        this.port = port;
        this.username = username;
        this.password = password;
        this.privateKey = privateKey;
        this.passphrase = passphrase;
        this.charset = charset;
        this.hostKeyVerifier = hostKeyVerifier;
    }

    @Override
    public Sftp create() throws Exception {
        // 密码登录
        JSch jsch = clientFactory.get();
        Session session = jsch.getSession(username, host, port);
        session.setTimeout(StorageSourceConnectionProperties.DEFAULT_CONNECTION_TIMEOUT_MILLIS);
        if (StringUtils.isBlank(privateKey)) {
            session.setPassword(password);
        } else {
            byte[] passphraseBytes = null;
            if (passphrase != null && !passphrase.isEmpty()) {
                passphraseBytes = passphrase.getBytes(StandardCharsets.UTF_8);
            }
            jsch.addIdentity(username, privateKey.getBytes(StandardCharsets.UTF_8), null, passphraseBytes);
        }
        Sftp sftp;
        try {
            connect(session);
            sftp = new Sftp(session, charset, StorageSourceConnectionProperties.DEFAULT_CONNECTION_TIMEOUT_MILLIS);
        } catch (Exception failure) {
            session.disconnect();
            throw failure;
        }
        if (log.isDebugEnabled()) {
            log.debug("Creating object: {}", sftp);
        }
        return sftp;
    }

    private void connect(Session session) throws JSchException {
        if (hostKeyVerifier == null) {
            session.setConfig("StrictHostKeyChecking", "no");
            session.connect(StorageSourceConnectionProperties.DEFAULT_CONNECTION_TIMEOUT_MILLIS);
            return;
        }
        SftpHostKeyVerifier.SessionCheck check = hostKeyVerifier.newSessionCheck();
        session.setHostKeyRepository(check);
        session.setConfig("StrictHostKeyChecking", "yes");
        session.setConfig("server_host_key", hostKeyVerifier.preferredAlgorithms(JSch.getConfig("server_host_key")));
        try {
            session.connect(StorageSourceConnectionProperties.DEFAULT_CONNECTION_TIMEOUT_MILLIS);
        } catch (JSchException e) {
            BizException mismatch = hostKeyVerifier.mismatchException(check);
            if (mismatch != null) {
                throw mismatch;
            }
            throw e;
        }
        hostKeyVerifier.confirm(check);
    }

}