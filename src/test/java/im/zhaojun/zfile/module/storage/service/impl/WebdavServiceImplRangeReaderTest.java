package im.zhaojun.zfile.module.storage.service.impl;

import im.zhaojun.zfile.module.storage.model.param.WebdavParam;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService.RangeReadUnsupportedException;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService.RangeReader;
import im.zhaojun.zfile.module.storage.testutil.RangeHttpFixture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("WebDAV 按区间读取")
class WebdavServiceImplRangeReaderTest {

    private static final String FILE_PATH = "/dav/media/v.mp4";

    private RangeHttpFixture fixture;

    private byte[] content;

    private WebdavServiceImpl service;

    @AfterEach
    void tearDown() {
        if (fixture != null) {
            fixture.close();
        }
    }

    @Test
    @DisplayName("携带鉴权和 Range 请求头，返回请求位置的内容")
    void read_partialContent_returnsBytesAtPosition() throws Exception {
        start(1000);
        byte[] buffer = new byte[10];

        int read;
        try (RangeReader reader = service.openRangeReader("/media/v.mp4")) {
            read = reader.read(500, buffer, 0, buffer.length);
        }

        assertEquals(10, read);
        assertArrayEquals(Arrays.copyOfRange(content, 500, 510), buffer);
        var headers = fixture.requestHeaders().get(0);
        assertEquals("bytes=500-509", headers.getFirst("Range"));
        assertEquals("Basic " + Base64.getEncoder().encodeToString("user:密码".getBytes(StandardCharsets.UTF_8)),
                headers.getFirst("Authorization"));
    }

    @Test
    @DisplayName("起始位置在文件末尾时返回 -1")
    void read_atEnd_returnsEof() throws Exception {
        start(1000);

        try (RangeReader reader = service.openRangeReader("/media/v.mp4")) {
            assertEquals(-1, reader.read(1000, new byte[10], 0, 10));
        }
    }

    @Test
    @DisplayName("服务端忽略 Range 时抛出不支持区间读取异常，且不继续读取文件剩余内容")
    void read_rangeIgnored_failsWithoutDrainingBody() throws Exception {
        start(64 * 1024 * 1024);
        fixture.setMode(RangeHttpFixture.Mode.IGNORE_RANGE);

        try (RangeReader reader = service.openRangeReader("/media/v.mp4")) {
            IOException e = assertThrows(RangeReadUnsupportedException.class,
                    () -> reader.read(4096, new byte[16], 0, 16));
            assertTrue(e.getMessage().contains("200"), e.getMessage());
        }
        long written = fixture.awaitBytesWritten();
        assertTrue(written < content.length / 4, "服务端写出 " + written + " 字节");
    }

    @Test
    @DisplayName("Content-Range 起始位置与请求不一致时抛出不支持区间读取异常")
    void read_shiftedContentRange_fails() throws Exception {
        start(1000);
        fixture.setMode(RangeHttpFixture.Mode.SHIFTED_RANGE);

        try (RangeReader reader = service.openRangeReader("/media/v.mp4")) {
            assertThrows(RangeReadUnsupportedException.class, () -> reader.read(100, new byte[10], 0, 10));
        }
    }

    private void start(int size) throws IOException {
        content = new byte[size];
        for (int i = 0; i < size; i++) {
            content[i] = (byte) (i * 31 + i / 251);
        }
        fixture = new RangeHttpFixture(FILE_PATH, content);
        WebdavParam param = new WebdavParam();
        ReflectionTestUtils.setField(param, "url", fixture.url(""));
        ReflectionTestUtils.setField(param, "basePath", "/dav");
        ReflectionTestUtils.setField(param, "username", "user");
        ReflectionTestUtils.setField(param, "password", "密码");
        service = new WebdavServiceImpl();
        ReflectionTestUtils.setField(service, "param", param);
        service.init();
    }

}