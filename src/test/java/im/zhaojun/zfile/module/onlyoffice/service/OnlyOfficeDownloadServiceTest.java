package im.zhaojun.zfile.module.onlyoffice.service;

import im.zhaojun.zfile.core.net.rest.testutil.TestHttpServer;
import im.zhaojun.zfile.module.storage.service.FileOperationOrchestrator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

@DisplayName("OnlyOffice 回调文件下载服务")
class OnlyOfficeDownloadServiceTest {

    private static final String ONLY_OFFICE_URL = "http://ds.example.com";

    private final OnlyOfficeDownloadService service = new OnlyOfficeDownloadService(mock(FileOperationOrchestrator.class));

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "ftp://ds.example.com/file", "http:///file", "ds.example.com/file", "http://ds example.com/f"})
    @DisplayName("回调地址不是带 host 的 http/https 地址时按地址非法拒绝，不发起连接")
    void openDownloadConnection_invalidCallbackUrl_rejects(String callbackUrl) {
        assertThrows(URISyntaxException.class, () -> service.openDownloadConnection(callbackUrl, ONLY_OFFICE_URL));
    }

    @Test
    @DisplayName("回调地址与配置的 Document Server 不同源时拒绝，不发起连接")
    void openDownloadConnection_originMismatch_rejects() {
        IOException exception = assertThrows(IOException.class,
                () -> service.openDownloadConnection("http://other.example.com/file", ONLY_OFFICE_URL));

        assertEquals("OnlyOffice 下载地址与配置的 Document Server 不匹配", exception.getMessage());
    }

    @Test
    @DisplayName("重定向到其他源时拒绝，不读取重定向目标内容")
    void openDownloadConnection_redirectToOtherOrigin_rejects() throws Exception {
        try (TestHttpServer documentServer = new TestHttpServer(); TestHttpServer otherServer = new TestHttpServer()) {
            otherServer.enqueue("/file", "ok");
            otherServer.start();
            documentServer.enqueueRedirect("/redirect", 302, otherServer.url("/file"));
            documentServer.start();

            IOException exception = assertThrows(IOException.class, () -> service.openDownloadConnection(
                    documentServer.url("/redirect"), documentServer.url("")));

            assertEquals("OnlyOffice 下载地址与配置的 Document Server 不匹配", exception.getMessage());
        }
    }

    @Test
    @DisplayName("同源重定向时跟随到最终地址并返回其内容")
    void openDownloadConnection_sameOriginRedirect_followsToContent() throws Exception {
        try (TestHttpServer documentServer = new TestHttpServer()) {
            documentServer.enqueueRedirect("/redirect", 302, documentServer.url("/file"));
            documentServer.enqueue("/file", "ok");
            documentServer.start();

            URLConnection connection = service.openDownloadConnection(documentServer.url("/redirect"), documentServer.url(""));

            try (InputStream inputStream = connection.getInputStream()) {
                assertEquals("ok", new String(inputStream.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
    }

}