package im.zhaojun.zfile.module.storage.service.base;

import im.zhaojun.zfile.core.exception.core.SystemException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpResponse;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("代理存储源内部文件流消费测试")
class AbstractProxyTransferServiceInternalDownloadTest {

    private final StubService service = new StubService();

    @Nested
    @DisplayName("consumeClientHttpResponseBody")
    class ConsumeClientHttpResponseBody {

        @Test
        @DisplayName("上游成功时在响应关闭前消费完整文件流")
        void consumeClientHttpResponseBody_success_consumesContent() throws Exception {
            byte[] content = "rest-history-content".getBytes(StandardCharsets.UTF_8);
            ClientHttpResponse response = mock(ClientHttpResponse.class);
            when(response.getStatusCode()).thenReturn(HttpStatus.OK);
            when(response.getBody()).thenReturn(new ByteArrayInputStream(content));
            AtomicReference<byte[]> consumedContent = new AtomicReference<>();

            service.consumeResponse(response,
                    inputStream -> consumedContent.set(inputStream.readAllBytes()));

            assertArrayEquals(content, consumedContent.get());
        }

        @Test
        @DisplayName("上游错误时不将错误页当作历史快照")
        void consumeClientHttpResponseBody_error_throwsSystemException() throws Exception {
            ClientHttpResponse response = mock(ClientHttpResponse.class);
            when(response.getStatusCode()).thenReturn(HttpStatus.BAD_GATEWAY);
            when(response.getBody()).thenReturn(new ByteArrayInputStream(
                    "upstream failed".getBytes(StandardCharsets.UTF_8)));

            assertThrows(SystemException.class,
                    () -> service.consumeResponse(response, inputStream -> inputStream.readAllBytes()));
        }

        @Test
        @DisplayName("上游返回部分内容时拒绝生成不完整快照")
        void consumeClientHttpResponseBody_partialContent_throwsSystemException() throws Exception {
            ClientHttpResponse response = mock(ClientHttpResponse.class);
            when(response.getStatusCode()).thenReturn(HttpStatus.PARTIAL_CONTENT);
            when(response.getBody()).thenReturn(new ByteArrayInputStream(
                    "partial-content".getBytes(StandardCharsets.UTF_8)));

            assertThrows(SystemException.class,
                    () -> service.consumeResponse(response, inputStream -> inputStream.readAllBytes()));
        }

    }

    private static class StubService extends AbstractProxyTransferServiceProxyTest.StubRestClientService {

        void consumeResponse(ClientHttpResponse response, DownloadStreamConsumer consumer) throws IOException {
            consumeClientHttpResponseBody(response, consumer);
        }

    }

}