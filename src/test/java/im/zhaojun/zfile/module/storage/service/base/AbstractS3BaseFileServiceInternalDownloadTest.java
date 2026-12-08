package im.zhaojun.zfile.module.storage.service.base;

import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.S3BaseParam;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.http.Abortable;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.http.SdkHttpResponse;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("S3 系内部文件流下载测试")
class AbstractS3BaseFileServiceInternalDownloadTest {

    @Mock
    private S3Client s3Client;

    private StubS3Service service;

    @BeforeEach
    void setUp() {
        service = new StubS3Service();
        S3BaseParam param = new S3BaseParam();
        ReflectionTestUtils.setField(param, "bucketName", "test-bucket");
        ReflectionTestUtils.setField(param, "basePath", "/base");
        ReflectionTestUtils.setField(service, "param", param);
        service.s3ClientNew = s3Client;
    }

    @Test
    @DisplayName("内部下载读取完整对象且不传递浏览器 Range")
    void consumeDownloadStream_fileExists_consumesFullObjectWithoutRange() throws Exception {
        byte[] content = "s3-history-content".getBytes(StandardCharsets.UTF_8);
        GetObjectResponse getObjectResponse = GetObjectResponse.builder()
                .contentLength((long) content.length)
                .build();
        ResponseInputStream<GetObjectResponse> responseInputStream = new ResponseInputStream<>(
                getObjectResponse,
                AbortableInputStream.create(new ByteArrayInputStream(content)));
        when(s3Client.getObject(any(GetObjectRequest.class))).thenReturn(responseInputStream);
        AtomicReference<byte[]> consumedContent = new AtomicReference<>();

        service.consumeDownloadStream("/docs/report.docx",
                inputStream -> consumedContent.set(inputStream.readAllBytes()));

        assertArrayEquals(content, consumedContent.get());
        ArgumentCaptor<GetObjectRequest> requestCaptor = ArgumentCaptor.forClass(GetObjectRequest.class);
        verify(s3Client).getObject(requestCaptor.capture());
        GetObjectRequest request = requestCaptor.getValue();
        assertEquals("test-bucket", request.bucket());
        assertEquals("base/docs/report.docx", request.key());
        assertNull(request.range());
    }

    @Test
    @DisplayName("按区间读取：请求对象的指定区间，返回请求位置的内容")
    void openRangeReader_partialContent_returnsBytesAtPosition() throws Exception {
        when(s3Client.getObject(any(GetObjectRequest.class)))
                .thenReturn(rangeResponse(206, "bytes 100-103/1000", "ABCD", () -> { }));
        byte[] buffer = new byte[4];

        try (var reader = service.openRangeReader("/docs/v.mp4")) {
            assertEquals(4, reader.read(100, buffer, 0, 4));
        }

        assertEquals("ABCD", new String(buffer, StandardCharsets.UTF_8));
        ArgumentCaptor<GetObjectRequest> requestCaptor = ArgumentCaptor.forClass(GetObjectRequest.class);
        verify(s3Client).getObject(requestCaptor.capture());
        assertEquals("base/docs/v.mp4", requestCaptor.getValue().key());
        assertEquals("bytes=100-103", requestCaptor.getValue().range());
    }

    @Test
    @DisplayName("按区间读取：服务端忽略 Range 返回完整对象时抛出不支持区间读取异常，并断开连接而不读完对象")
    void openRangeReader_rangeIgnored_throwsUnsupportedAndAborts() throws Exception {
        AtomicBoolean aborted = new AtomicBoolean();
        when(s3Client.getObject(any(GetObjectRequest.class)))
                .thenReturn(rangeResponse(200, null, "full-object", () -> aborted.set(true)));

        try (var reader = service.openRangeReader("/docs/v.mp4")) {
            assertThrows(AbstractProxyTransferService.RangeReadUnsupportedException.class,
                    () -> reader.read(100, new byte[4], 0, 4));
        }

        assertTrue(aborted.get());
    }

    private static ResponseInputStream<GetObjectResponse> rangeResponse(int status, String contentRange, String body,
                                                                       Abortable abortable) {
        GetObjectResponse response = (GetObjectResponse) GetObjectResponse.builder()
                .contentRange(contentRange)
                .sdkHttpResponse(SdkHttpResponse.builder().statusCode(status).build())
                .build();
        return new ResponseInputStream<>(response, AbortableInputStream.create(
                new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)), abortable));
    }

    private static class StubS3Service extends AbstractS3BaseFileService<S3BaseParam> {

        @Override
        public void init() {
        }

        @Override
        public StorageSourceMetadata getStorageSourceMetadata() {
            return new StorageSourceMetadata();
        }

        @Override
        public StorageTypeEnum getStorageTypeEnum() {
            return StorageTypeEnum.S3;
        }

    }

}