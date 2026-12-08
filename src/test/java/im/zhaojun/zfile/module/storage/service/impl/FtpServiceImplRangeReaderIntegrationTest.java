package im.zhaojun.zfile.module.storage.service.impl;

import im.zhaojun.zfile.module.storage.model.param.FtpParam;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService.RangeReadUnsupportedException;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService.RangeReader;
import org.apache.ftpserver.FtpServer;
import org.apache.ftpserver.FtpServerFactory;
import org.apache.ftpserver.command.Command;
import org.apache.ftpserver.command.CommandFactoryFactory;
import org.apache.ftpserver.command.impl.REST;
import org.apache.ftpserver.ftplet.DefaultFtpReply;
import org.apache.ftpserver.listener.ListenerFactory;
import org.apache.ftpserver.usermanager.impl.BaseUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("FTP 按区间读取")
class FtpServiceImplRangeReaderIntegrationTest {

    private static final int FILE_SIZE = 3 * 1024 * 1024;

    @TempDir
    private Path ftpRoot;

    private FtpServer server;

    private FtpServiceImpl service;

    private byte[] content;

    @AfterEach
    void tearDown() {
        if (service != null) {
            service.destroy();
        }
        if (server != null) {
            server.stop();
        }
    }

    /**
     * 服务端对 REST 命令的处理方式。
     */
    private enum RestMode {

        /**
         * 使用 FtpServer 默认实现，接受任意偏移.
         */
        DEFAULT,

        /**
         * 偏移不小于文件大小时拒绝，与部分服务端的行为一致.
         */
        REJECT_PAST_END,

        /**
         * 拒绝全部 REST 命令.
         */
        REJECT_ALL

    }

    @Test
    @DisplayName("从指定位置读取，读满长度后提前结束的传输不影响后续读取")
    void read_partialTransfers_returnBytesAtPositionAndKeepWorking() throws Exception {
        start(RestMode.DEFAULT);

        try (RangeReader reader = service.openRangeReader("/video.bin")) {
            for (long position : new long[]{1_000_000, 17, 2_500_000, 0, 1_000_000}) {
                byte[] buffer = new byte[4096];
                int read = reader.read(position, buffer, 0, buffer.length);

                assertEquals(buffer.length, read);
                assertArrayEquals(Arrays.copyOfRange(content, (int) position, (int) position + buffer.length), buffer,
                        "位置 " + position);
            }
        }
    }

    @Test
    @DisplayName("区间超出文件末尾时只返回剩余字节，起始位置在末尾或之后时返回 -1")
    void read_nearAndPastEnd_returnsRemainingThenEof() throws Exception {
        start(RestMode.REJECT_PAST_END);

        try (RangeReader reader = service.openRangeReader("/video.bin")) {
            byte[] buffer = new byte[100];
            int tail = reader.read(FILE_SIZE - 30, buffer, 0, buffer.length);

            assertEquals(30, tail);
            assertArrayEquals(Arrays.copyOfRange(content, FILE_SIZE - 30, FILE_SIZE), Arrays.copyOf(buffer, 30));
            assertEquals(-1, reader.read(FILE_SIZE, buffer, 0, buffer.length));
            assertEquals(-1, reader.read(FILE_SIZE + 10L, buffer, 0, buffer.length));
        }
    }

    @Test
    @DisplayName("服务端拒绝 REST 时抛出不支持区间读取异常，不从文件开头读取，连接仍可继续使用")
    void read_restRejected_failsAndKeepsConnectionUsable() throws Exception {
        start(RestMode.REJECT_ALL);

        try (RangeReader reader = service.openRangeReader("/video.bin")) {
            IOException e = assertThrows(RangeReadUnsupportedException.class,
                    () -> reader.read(4096, new byte[16], 0, 16));
            assertTrue(e.getMessage().contains("502"), e.getMessage());

            byte[] buffer = new byte[16];
            assertEquals(16, reader.read(0, buffer, 0, buffer.length));
            assertArrayEquals(Arrays.copyOf(content, 16), buffer);
        }
    }

    @Test
    @DisplayName("REST 成功但 RETR 被拒绝时抛出普通 IOException，不视为不支持区间读取")
    void read_retrRejected_throwsRetryableIoException() throws Exception {
        start(RestMode.DEFAULT);

        try (RangeReader reader = service.openRangeReader("/missing.bin")) {
            IOException e = assertThrows(IOException.class, () -> reader.read(4096, new byte[16], 0, 16));
            assertEquals(IOException.class, e.getClass());
            assertTrue(e.getMessage().contains("550"), e.getMessage());
        }
    }

    private void start(RestMode restMode) throws Exception {
        content = new byte[FILE_SIZE];
        for (int i = 0; i < FILE_SIZE; i++) {
            content[i] = (byte) (i * 31 + i / 997);
        }
        Files.write(ftpRoot.resolve("video.bin"), content);

        FtpServerFactory factory = new FtpServerFactory();
        ListenerFactory listener = new ListenerFactory();
        listener.setServerAddress("127.0.0.1");
        listener.setPort(0);
        factory.addListener("default", listener.createListener());
        if (restMode != RestMode.DEFAULT) {
            Command defaultRest = new REST();
            CommandFactoryFactory commands = new CommandFactoryFactory();
            commands.addCommand("REST", (session, context, request) -> {
                if (restMode == RestMode.REJECT_PAST_END && Long.parseLong(request.getArgument()) < FILE_SIZE) {
                    defaultRest.execute(session, context, request);
                    return;
                }
                session.resetState();
                session.write(new DefaultFtpReply(restMode == RestMode.REJECT_ALL ? 502 : 554, "REST rejected."));
            });
            factory.setCommandFactory(commands.createCommandFactory());
        }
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
        ReflectionTestUtils.setField(param, "encoding", "UTF-8");
        ReflectionTestUtils.setField(param, "ftpMode", FtpServiceImpl.FTP_MODE_PASSIVE);
        service = new FtpServiceImpl();
        ReflectionTestUtils.setField(service, "param", param);
        service.init();
    }

}