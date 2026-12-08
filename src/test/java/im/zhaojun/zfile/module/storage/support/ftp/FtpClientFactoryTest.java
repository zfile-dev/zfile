package im.zhaojun.zfile.module.storage.support.ftp;

import cn.hutool.extra.ftp.Ftp;
import im.zhaojun.zfile.module.storage.model.param.FtpParam;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.storage.service.impl.FtpServiceImpl;
import org.apache.commons.net.ftp.FTPClient;
import org.apache.commons.net.ftp.FTPSClient;
import org.apache.ftpserver.FtpServer;
import org.apache.ftpserver.FtpServerFactory;
import org.apache.ftpserver.ftplet.DefaultFtpReply;
import org.apache.ftpserver.ftplet.DefaultFtplet;
import org.apache.ftpserver.ftplet.FtpException;
import org.apache.ftpserver.ftplet.FtpRequest;
import org.apache.ftpserver.ftplet.FtpSession;
import org.apache.ftpserver.ftplet.FtpletResult;
import org.apache.ftpserver.listener.ListenerFactory;
import org.apache.ftpserver.ssl.SslConfigurationFactory;
import org.apache.ftpserver.usermanager.impl.BaseUser;
import org.apache.ftpserver.usermanager.impl.WritePermission;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import javax.net.ssl.SSLException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("FTP 与 FTPS 真实连接和传输")
@ResourceLock(Resources.SYSTEM_PROPERTIES)
@Timeout(30)
class FtpClientFactoryTest {

    private static final String KEYSTORE_PASSWORD = "ftps-fixture";

    private static final List<String> TRUSTSTORE_PROPERTIES = List.of(
            "javax.net.ssl.trustStore", "javax.net.ssl.trustStorePassword", "javax.net.ssl.trustStoreType");

    @TempDir
    private static Path certificates;

    @TempDir
    private Path ftpRoot;

    private static Path trustedStore;

    private static Path untrustedStore;

    private final Map<String, String> originalProperties = new HashMap<>();

    private final List<String> commands = new CopyOnWriteArrayList<>();

    private final CountDownLatch disconnected = new CountDownLatch(1);

    private FtpServer server;

    private int port;

    private boolean rejectProtectedData;

    private String rejectedCommand;

    @BeforeAll
    static void createCertificates() throws Exception {
        trustedStore = certificates.resolve("ftps.p12");
        Process keytool = new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "keytool").toString(),
                "-genkeypair", "-alias", "ftps", "-keyalg", "RSA", "-keysize", "2048",
                "-validity", "2", "-dname", "CN=localhost", "-ext", "SAN=dns:localhost",
                "-storetype", "PKCS12", "-keystore", trustedStore.toString(),
                "-storepass", KEYSTORE_PASSWORD, "-keypass", KEYSTORE_PASSWORD, "-noprompt")
                .redirectErrorStream(true).start();
        String output = new String(keytool.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, keytool.waitFor(), output);

        untrustedStore = certificates.resolve("untrusted.p12");
        KeyStore emptyStore = KeyStore.getInstance("PKCS12");
        emptyStore.load(null, KEYSTORE_PASSWORD.toCharArray());
        try (var outputStream = Files.newOutputStream(untrustedStore)) {
            emptyStore.store(outputStream, KEYSTORE_PASSWORD.toCharArray());
        }
    }

    @BeforeEach
    void setUpTrustStore() {
        for (String property : TRUSTSTORE_PROPERTIES) {
            originalProperties.put(property, System.getProperty(property));
        }
        System.setProperty("javax.net.ssl.trustStore", trustedStore.toString());
        System.setProperty("javax.net.ssl.trustStorePassword", KEYSTORE_PASSWORD);
        System.setProperty("javax.net.ssl.trustStoreType", "PKCS12");
    }

    @AfterEach
    void tearDown() {
        try {
            if (server != null) {
                server.stop();
            }
        } finally {
            for (String property : TRUSTSTORE_PROPERTIES) {
                String original = originalProperties.get(property);
                if (original == null) {
                    System.clearProperty(property);
                } else {
                    System.setProperty(property, original);
                }
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"ftp,passive", "ftp,active", "ftpsExplicit,passive", "ftpsExplicit,active",
            "ftpsImplicit,passive", "ftpsImplicit,active"})
    @DisplayName("在线协议配置应贯通建目录、上传、列目录、下载、重命名和删除")
    void storageService_shouldTransferFiles(String protocol, String mode) throws Exception {
        startServer(protocol);
        FtpParam param = new FtpParam();
        ReflectionTestUtils.setField(param, "host", "localhost");
        ReflectionTestUtils.setField(param, "port", port);
        ReflectionTestUtils.setField(param, "username", "fixture");
        ReflectionTestUtils.setField(param, "password", "fixture");
        ReflectionTestUtils.setField(param, "encoding", "UTF-8");
        ReflectionTestUtils.setField(param, "basePath", "/");
        ReflectionTestUtils.setField(param, "ftpMode", mode);
        ReflectionTestUtils.setField(param, "ftpProtocol", protocol);
        FtpServiceImpl service = new FtpServiceImpl();
        service.param = param;
        service.init();
        try (StorageContextFlag.Scope ignored = StorageContextFlag.ROOT_IO.enter()) {
            assertTrue(service.newFolder("/", "测试目录"));
            byte[] content = new byte[]{0, 1, 10, 13, 127, (byte) 255};
            service.uploadFile("/测试目录/文件.bin", new ByteArrayInputStream(content), (long) content.length);
            assertArrayEquals(content, Files.readAllBytes(ftpRoot.resolve("测试目录/文件.bin")));

            Ftp ftp = service.getClientFromPool();
            try {
                FTPClient client = ftp.getClient();
                assertEquals("文件.bin", ftp.lsFiles("/测试目录")[0].getName());
                ByteArrayOutputStream downloaded = new ByteArrayOutputStream();
                assertTrue(client.retrieveFile("/测试目录/文件.bin", downloaded));
                assertArrayEquals(content, downloaded.toByteArray());
                assertTrue(ftp.cd("/"));
                if (!FtpParam.PROTOCOL_FTP.equals(protocol)) {
                    FTPSClient ftpsClient = assertInstanceOf(FTPSClient.class, client);
                    assertTrue(ftpsClient.isEndpointCheckingEnabled());
                    assertTrue(commands.contains("PBSZ 0"));
                    assertTrue(commands.contains("PROT P"));
                    assertEquals(FtpParam.PROTOCOL_FTPS_EXPLICIT.equals(protocol), commands.contains("AUTH TLS"));
                } else {
                    assertFalse(client instanceof FTPSClient);
                    assertFalse(commands.contains("PROT P"));
                }
            } finally {
                ftp.close();
            }
            assertTrue(service.moveFile("/测试目录", "文件.bin", "/测试目录", "重命名.bin"));
            assertTrue(service.deleteFile("/测试目录", "重命名.bin"));
            assertTrue(service.deleteFolder("/", "测试目录"));
            assertFalse(Files.exists(ftpRoot.resolve("测试目录")));
        } finally {
            service.destroy();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {FtpParam.PROTOCOL_FTPS_EXPLICIT, FtpParam.PROTOCOL_FTPS_IMPLICIT})
    @DisplayName("不可信的 FTPS 证书应导致连接失败")
    void create_shouldRejectUntrustedCertificate(String protocol) throws Exception {
        startServer(protocol);
        System.setProperty("javax.net.ssl.trustStore", untrustedStore.toString());

        assertThrows(SSLException.class, () -> factory(protocol, "localhost", "fixture").create());
    }

    @ParameterizedTest
    @ValueSource(strings = {FtpParam.PROTOCOL_FTPS_EXPLICIT, FtpParam.PROTOCOL_FTPS_IMPLICIT})
    @DisplayName("证书地址不匹配时应拒绝 FTPS 连接")
    void create_shouldRejectCertificateHostnameMismatch(String protocol) throws Exception {
        startServer(protocol);

        assertThrows(SSLException.class, () -> factory(protocol, "127.0.0.1", "fixture").create());
    }

    @ParameterizedTest
    @ValueSource(strings = {FtpParam.PROTOCOL_FTPS_EXPLICIT, FtpParam.PROTOCOL_FTPS_IMPLICIT})
    @DisplayName("FTPS 认证失败应保留响应码并释放连接")
    void create_shouldDisconnectOnLoginFailure(String protocol) throws Exception {
        startServer(protocol);

        IOException exception = assertThrows(IOException.class,
                () -> factory(protocol, "localhost", "wrong-password").create());

        assertTrue(exception.getMessage().contains("530"));
        assertTrue(disconnected.await(5, TimeUnit.SECONDS));
    }

    @ParameterizedTest
    @ValueSource(strings = {FtpParam.PROTOCOL_FTPS_EXPLICIT, FtpParam.PROTOCOL_FTPS_IMPLICIT})
    @DisplayName("服务端拒绝加密数据通道时应失败并释放连接")
    void create_shouldFailWhenProtectedDataIsRejected(String protocol) throws Exception {
        rejectProtectedData = true;
        startServer(protocol);

        SSLException exception = assertThrows(SSLException.class,
                () -> factory(protocol, "localhost", "fixture").create());

        assertTrue(exception.getMessage().contains("534"));
        assertFalse(commands.contains("PROT C"));
        assertTrue(disconnected.await(5, TimeUnit.SECONDS));
    }

    @ParameterizedTest
    @ValueSource(strings = {FtpParam.PROTOCOL_FTPS_EXPLICIT, FtpParam.PROTOCOL_FTPS_IMPLICIT})
    @DisplayName("FTPS 配置连接普通 FTP 服务端时应失败")
    void create_shouldRequireTls(String protocol) throws Exception {
        startServer(FtpParam.PROTOCOL_FTP);

        assertThrows(IOException.class, () -> factory(protocol, "localhost", "fixture").create());
        assertFalse(commands.contains("USER fixture"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"ftps", "unknown"})
    @DisplayName("无效协议应在建立连接前被拒绝")
    void constructor_shouldRejectInvalidProtocol(String protocol) {
        assertThrows(IllegalArgumentException.class, () -> factory(protocol, "localhost", "fixture"));
    }

    @ParameterizedTest(name = "请求 UTF-8 {0}，拒绝 {1}")
    @CsvSource(nullValues = "none", value = {"true,none,true", "false,none,false", "true,FEAT,false", "true,OPTS,true"})
    @DisplayName("请求 UTF-8 文件名且服务端在 FEAT 中列出 UTF8 时才发送 OPTS UTF8 ON，服务端拒绝时连接照常可用")
    void create_requestsUtf8FilenamesOnlyWhenAdvertised(boolean requestUtf8, String rejected, boolean optsSent)
            throws Exception {
        rejectedCommand = rejected;
        startServer(FtpParam.PROTOCOL_FTP);

        Ftp ftp = new FtpClientFactory("localhost", port, "fixture", "fixture", StandardCharsets.UTF_8, requestUtf8,
                FtpServiceImpl.FTP_MODE_PASSIVE, FtpParam.PROTOCOL_FTP).create();
        try {
            assertEquals("/", ftp.pwd());
        } finally {
            ftp.close();
        }

        assertEquals(optsSent, commands.contains("OPTS UTF8 ON"), commands.toString());
    }

    private FtpClientFactory factory(String protocol, String host, String password) {
        return new FtpClientFactory(host, port, "fixture", password, StandardCharsets.UTF_8, true,
                FtpServiceImpl.FTP_MODE_PASSIVE, protocol);
    }

    private void startServer(String protocol) throws Exception {
        FtpServerFactory factory = new FtpServerFactory();
        ListenerFactory listener = new ListenerFactory();
        listener.setServerAddress("127.0.0.1");
        listener.setPort(0);
        if (!FtpParam.PROTOCOL_FTP.equals(protocol)) {
            SslConfigurationFactory ssl = new SslConfigurationFactory();
            ssl.setKeystoreFile(trustedStore.toFile());
            ssl.setKeystorePassword(KEYSTORE_PASSWORD);
            ssl.setKeyPassword(KEYSTORE_PASSWORD);
            ssl.setKeystoreType("PKCS12");
            listener.setSslConfiguration(ssl.createSslConfiguration());
            listener.setImplicitSsl(FtpParam.PROTOCOL_FTPS_IMPLICIT.equals(protocol));
        }
        factory.addListener("default", listener.createListener());
        factory.setFtplets(new HashMap<>(Map.of("commands", new DefaultFtplet() {

            @Override
            public FtpletResult beforeCommand(FtpSession session, FtpRequest request) throws FtpException {
                commands.add(request.getCommand() + " " + request.getArgument());
                if (rejectProtectedData && "PROT".equals(request.getCommand())) {
                    session.write(new DefaultFtpReply(534, "Protected data connections rejected"));
                    return FtpletResult.SKIP;
                }
                if (request.getCommand().equals(rejectedCommand)) {
                    session.write(new DefaultFtpReply(502, "Command not implemented"));
                    return FtpletResult.SKIP;
                }
                return FtpletResult.DEFAULT;
            }

            @Override
            public FtpletResult onDisconnect(FtpSession session) {
                disconnected.countDown();
                return FtpletResult.DEFAULT;
            }

        })));
        BaseUser user = new BaseUser();
        user.setName("fixture");
        user.setPassword("fixture");
        user.setHomeDirectory(ftpRoot.toString());
        user.setAuthorities(List.of(new WritePermission()));
        factory.getUserManager().save(user);
        server = factory.createServer();
        server.start();
        port = factory.getListener("default").getPort();
    }

}