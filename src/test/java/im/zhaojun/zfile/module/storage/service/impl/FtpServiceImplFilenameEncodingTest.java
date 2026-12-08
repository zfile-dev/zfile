package im.zhaojun.zfile.module.storage.service.impl;

import im.zhaojun.zfile.module.storage.model.param.FtpParam;
import im.zhaojun.zfile.module.storage.model.result.FilenameEncodingDetectResult;
import org.apache.ftpserver.FtpServer;
import org.apache.ftpserver.FtpServerFactory;
import org.apache.ftpserver.ftplet.DefaultFtplet;
import org.apache.ftpserver.ftplet.FtpRequest;
import org.apache.ftpserver.ftplet.FtpSession;
import org.apache.ftpserver.ftplet.FtpletResult;
import org.apache.ftpserver.listener.ListenerFactory;
import org.apache.ftpserver.usermanager.impl.BaseUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("FTP 文件名编码检测")
class FtpServiceImplFilenameEncodingTest {

    @TempDir
    private Path ftpRoot;

    private FtpServer server;

    private FtpServiceImpl service;

    private final List<String> commands = new CopyOnWriteArrayList<>();

    @AfterEach
    void tearDown() {
        if (service != null) {
            service.destroy();
        }
        if (server != null) {
            server.stop();
        }
    }

    @Test
    @DisplayName("不使用已选编码，按原始字节读取文件名并进入非英文名称的子目录")
    void detect_readsRawNamesIndependentOfConfiguredEncoding() throws Exception {
        Assumptions.assumeTrue("UTF-8".equals(System.getProperty("sun.jnu.encoding")), "需要 UTF-8 文件系统编码");
        Files.createDirectories(ftpRoot.resolve("资料"));
        Files.writeString(ftpRoot.resolve("资料").resolve("报告.txt"), "x");
        Files.writeString(ftpRoot.resolve("readme.md"), "x");
        start("GBK");

        FilenameEncodingDetectResult result = service.detectFilenameEncoding();

        assertTrue(result.isSuccess(), result.getMessage());
        assertEquals("UTF-8", result.getRecommendedEncoding());
        assertEquals(List.of("资料", "报告.txt"), result.getCandidates().getFirst().getSampleNames());
        assertTrue(commands.contains("OPTS UTF8 ON"), commands.toString());
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"UTF-8,true", "GBK,false"})
    @DisplayName("选用 UTF-8 时请求服务端使用 UTF-8 文件名，选用其他编码时不请求")
    void connect_requestsUtf8FilenamesOnlyForUtf8(String encoding, boolean optsSent) throws Exception {
        start(encoding);

        service.testConnection();

        assertEquals(optsSent, commands.contains("OPTS UTF8 ON"), commands.toString());
    }

    private void start(String encoding) throws Exception {
        FtpServerFactory factory = new FtpServerFactory();
        ListenerFactory listener = new ListenerFactory();
        listener.setServerAddress("127.0.0.1");
        listener.setPort(0);
        factory.addListener("default", listener.createListener());
        factory.setFtplets(new HashMap<>(Map.of("commands", new DefaultFtplet() {

            @Override
            public FtpletResult beforeCommand(FtpSession session, FtpRequest request) {
                commands.add(request.getRequestLine());
                return FtpletResult.DEFAULT;
            }

        })));
        BaseUser user = new BaseUser();
        user.setName("fixture");
        user.setPassword("fixture");
        user.setHomeDirectory(ftpRoot.toString());
        factory.getUserManager().save(user);
        server = factory.createServer();
        server.start();

        FtpParam param = new FtpParam();
        ReflectionTestUtils.setField(param, "basePath", "/");
        ReflectionTestUtils.setField(param, "host", "127.0.0.1");
        ReflectionTestUtils.setField(param, "port", factory.getListener("default").getPort());
        ReflectionTestUtils.setField(param, "username", "fixture");
        ReflectionTestUtils.setField(param, "password", "fixture");
        ReflectionTestUtils.setField(param, "encoding", encoding);
        ReflectionTestUtils.setField(param, "ftpMode", FtpServiceImpl.FTP_MODE_PASSIVE);
        service = new FtpServiceImpl();
        ReflectionTestUtils.setField(service, "param", param);
        service.init();
    }

}