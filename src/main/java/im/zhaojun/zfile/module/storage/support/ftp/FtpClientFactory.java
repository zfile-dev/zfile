package im.zhaojun.zfile.module.storage.support.ftp;

import cn.hutool.extra.ftp.Ftp;
import cn.hutool.extra.ftp.FtpMode;
import im.zhaojun.zfile.module.storage.constant.StorageSourceConnectionProperties;
import im.zhaojun.zfile.module.storage.model.param.FtpParam;
import im.zhaojun.zfile.module.storage.service.impl.FtpServiceImpl;
import im.zhaojun.zfile.module.storage.support.AbstractPooledClientFactory;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.net.ftp.FTP;
import org.apache.commons.net.ftp.FTPClient;
import org.apache.commons.net.ftp.FTPReply;
import org.apache.commons.net.ftp.FTPSClient;

import java.io.IOException;
import java.nio.charset.Charset;
import java.time.Duration;

@Slf4j
public class FtpClientFactory extends AbstractPooledClientFactory<Ftp> {

    private final String host;

    private final int port;

    private final String username;

    private final String password;

    private final Charset charset;

    /**
     * 登录后若服务端在 FEAT 中列出 UTF8，发送 OPTS UTF8 ON。部分服务端（如中文 Windows 上的 Serv-U）收到该命令后
     * 才以 UTF-8 收发文件名，否则使用系统编码；服务端拒绝该命令时保持原编码，连接照常建立。
     */
    private final boolean requestUtf8Filenames;

    private final String ftpMode;

    private final String ftpProtocol;


    public FtpClientFactory(String host, int port, String username, String password, Charset charset,
            boolean requestUtf8Filenames, String ftpMode, String ftpProtocol) {
        if (!FtpParam.isValidProtocol(ftpProtocol)) {
            throw new IllegalArgumentException("FTP 连接协议必须为 FTP、显式 FTPS 或隐式 FTPS");
        }
        this.host = host;
        this.port = port;
        this.username = username;
        this.password = password;
        this.charset = charset;
        this.requestUtf8Filenames = requestUtf8Filenames;
        this.ftpMode = ftpMode;
        this.ftpProtocol = ftpProtocol;
    }

    @Override
    public Ftp create() throws Exception {
        FTPClient client;
        if (FtpParam.PROTOCOL_FTP.equals(ftpProtocol)) {
            client = new FTPClient();
            client.setRemoteVerificationEnabled(false);
        } else {
            FTPSClient ftpsClient = new FTPSClient(FtpParam.PROTOCOL_FTPS_IMPLICIT.equals(ftpProtocol));
            ftpsClient.setTrustManager(null);
            ftpsClient.setEndpointCheckingEnabled(true);
            ftpsClient.setDefaultTimeout(StorageSourceConnectionProperties.DEFAULT_READ_TIMEOUT_SECONDS * 1000);
            ftpsClient.setDataTimeout(Duration.ofSeconds(StorageSourceConnectionProperties.DEFAULT_READ_TIMEOUT_SECONDS));
            client = ftpsClient;
        }
        client.setControlEncoding(charset.name());
        client.setConnectTimeout(StorageSourceConnectionProperties.DEFAULT_CONNECTION_TIMEOUT_MILLIS);
        try {
            client.connect(host, port);
            if (!FTPReply.isPositiveCompletion(client.getReplyCode())) {
                throw new IOException("FTP 连接失败，服务端响应码: " + client.getReplyCode());
            }
            if (!client.login(username, password)) {
                throw new IOException("FTP 登录失败，服务端响应码: " + client.getReplyCode());
            }
            if (client instanceof FTPSClient ftpsClient) {
                ftpsClient.execPBSZ(0);
                ftpsClient.execPROT("P");
            }
            if (requestUtf8Filenames && client.hasFeature("UTF8")) {
                client.sendCommand("OPTS", "UTF8 ON");
            }
            if (!client.setFileType(FTP.BINARY_FILE_TYPE)) {
                throw new IOException("FTP 设置二进制传输模式失败，服务端响应码: " + client.getReplyCode());
            }
            client.setListHiddenFiles(true);
            Ftp ftp = new Ftp(client);
            ftp.setMode(FtpServiceImpl.FTP_MODE_ACTIVE.equals(ftpMode) ? FtpMode.Active : FtpMode.Passive);
            if (log.isDebugEnabled()) {
                log.debug("Creating object: {}", ftp);
            }
            return ftp;
        } catch (Exception exception) {
            if (client.isConnected()) {
                try {
                    client.disconnect();
                } catch (IOException disconnectException) {
                    exception.addSuppressed(disconnectException);
                }
            }
            throw exception;
        }
    }

}