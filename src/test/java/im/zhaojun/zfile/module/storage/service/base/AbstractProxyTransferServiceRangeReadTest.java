package im.zhaojun.zfile.module.storage.service.base;

import im.zhaojun.zfile.core.net.rest.manager.RestClientManager;
import im.zhaojun.zfile.module.storage.testutil.RangeHttpFixture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("代理存储源按区间读取 HTTP 响应")
class AbstractProxyTransferServiceRangeReadTest {

    private static final String PATH = "/file.bin";

    private RangeHttpFixture fixture;

    private final RestClient restClient = new RestClientManager().create(_ -> {
    }).getStreamingRestClient();

    @AfterEach
    void tearDown() {
        if (fixture != null) {
            fixture.close();
        }
    }

    @Test
    @DisplayName("按请求区间读取，读到的内容从请求位置开始")
    void readRange_partialContent_returnsBytesAtPosition() throws Exception {
        byte[] content = content(1000);
        fixture = new RangeHttpFixture(PATH, content);
        byte[] buffer = new byte[20];

        int read = AbstractProxyTransferService.readRange(restClient.get().uri(fixture.url(PATH)), 300, buffer, 5, 10);

        assertEquals(10, read);
        assertArrayEquals(Arrays.copyOfRange(content, 300, 310), Arrays.copyOfRange(buffer, 5, 15));
        assertEquals("bytes=300-309", fixture.requestHeaders().get(0).getFirst("Range"));
    }

    @Test
    @DisplayName("区间超出文件末尾时只返回剩余字节，起始位置在末尾时返回 -1")
    void readRange_nearAndAtEnd_returnsRemainingThenEof() throws Exception {
        byte[] content = content(100);
        fixture = new RangeHttpFixture(PATH, content);
        byte[] buffer = new byte[50];

        int tail = AbstractProxyTransferService.readRange(restClient.get().uri(fixture.url(PATH)), 90, buffer, 0, 50);
        int atEnd = AbstractProxyTransferService.readRange(restClient.get().uri(fixture.url(PATH)), 100, buffer, 0, 50);

        assertEquals(10, tail);
        assertArrayEquals(Arrays.copyOfRange(content, 90, 100), Arrays.copyOf(buffer, 10));
        assertEquals(-1, atEnd);
    }

    @Test
    @DisplayName("服务端忽略 Range 返回完整文件时抛出不支持区间读取异常，且不继续读取文件剩余内容")
    void readRange_rangeIgnored_failsWithoutDrainingBody() throws Exception {
        byte[] content = content(64 * 1024 * 1024);
        fixture = new RangeHttpFixture(PATH, content);
        fixture.setMode(RangeHttpFixture.Mode.IGNORE_RANGE);

        IOException e = assertThrows(AbstractProxyTransferService.RangeReadUnsupportedException.class,
                () -> AbstractProxyTransferService.readRange(restClient.get().uri(fixture.url(PATH)), 1024,
                        new byte[16], 0, 16));

        assertTrue(e.getMessage().contains("200"), e.getMessage());
        long written = fixture.awaitBytesWritten();
        assertTrue(written < content.length / 4, "服务端写出 " + written + " 字节");
    }

    @Test
    @DisplayName("Content-Range 起始位置与请求不一致时抛出不支持区间读取异常")
    void readRange_shiftedContentRange_fails() throws Exception {
        fixture = new RangeHttpFixture(PATH, content(1000));
        fixture.setMode(RangeHttpFixture.Mode.SHIFTED_RANGE);

        IOException e = assertThrows(AbstractProxyTransferService.RangeReadUnsupportedException.class,
                () -> AbstractProxyTransferService.readRange(restClient.get().uri(fixture.url(PATH)), 300,
                        new byte[10], 0, 10));

        assertTrue(e.getMessage().contains("bytes 301-"), e.getMessage());
    }

    @Test
    @DisplayName("服务端返回错误状态码时抛出普通 IOException，不视为不支持区间读取")
    void readRange_errorStatus_throwsRetryableIoException() throws Exception {
        fixture = new RangeHttpFixture(PATH, content(1000));
        fixture.setMode(RangeHttpFixture.Mode.UNAVAILABLE);

        IOException e = assertThrows(IOException.class, () -> AbstractProxyTransferService.readRange(
                restClient.get().uri(fixture.url(PATH)), 300, new byte[10], 0, 10));

        assertEquals(IOException.class, e.getClass());
        assertTrue(e.getMessage().contains("503"), e.getMessage());
    }

    private static byte[] content(int size) {
        byte[] content = new byte[size];
        for (int i = 0; i < size; i++) {
            content[i] = (byte) (i * 31 + i / 251);
        }
        return content;
    }

}