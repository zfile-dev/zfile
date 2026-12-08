package im.zhaojun.zfile.module.storage.service.impl;

import com.upyun.RestManager;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.module.storage.model.param.UpYunParam;
import okhttp3.MediaType;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("UpYun 内部文件流下载测试")
class UpYunServiceImplInternalDownloadTest {

    @Mock
    private RestManager restManager;

    private UpYunServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new UpYunServiceImpl();
        UpYunParam param = new UpYunParam();
        ReflectionTestUtils.setField(param, "basePath", "/base");
        ReflectionTestUtils.setField(service, "param", param);
        ReflectionTestUtils.setField(service, "restManager", restManager);
    }

    @Test
    @DisplayName("上游成功时消费完整文件流")
    void consumeDownloadStream_success_consumesContent() throws Exception {
        byte[] content = "upyun-history-content".getBytes(StandardCharsets.UTF_8);
        Response response = createResponse(200, content);
        when(restManager.readFile("/base/docs/report.docx")).thenReturn(response);
        AtomicReference<byte[]> consumedContent = new AtomicReference<>();

        service.consumeDownloadStream("/docs/report.docx",
                inputStream -> consumedContent.set(inputStream.readAllBytes()));

        assertArrayEquals(content, consumedContent.get());
    }

    @Test
    @DisplayName("上游错误时不将错误页当作历史快照")
    void consumeDownloadStream_error_throwsSystemException() throws Exception {
        Response response = createResponse(404, "not found".getBytes(StandardCharsets.UTF_8));
        when(restManager.readFile("/base/docs/report.docx")).thenReturn(response);

        assertThrows(SystemException.class, () -> service.consumeDownloadStream(
                "/docs/report.docx", inputStream -> inputStream.readAllBytes()));
    }

    private static Response createResponse(int statusCode, byte[] body) {
        return new Response.Builder()
                .request(new Request.Builder().url("https://upyun.example/file").build())
                .protocol(Protocol.HTTP_1_1)
                .code(statusCode)
                .message(statusCode == 200 ? "OK" : "Error")
                .body(ResponseBody.create(body, MediaType.get("application/octet-stream")))
                .build();
    }

}