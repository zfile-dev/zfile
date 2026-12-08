package im.zhaojun.zfile.module.storage.service.impl;

import com.sun.net.httpserver.HttpServer;
import im.zhaojun.zfile.core.io.ResettableFileInputStream;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.storage.model.bo.S3MultipartTokenPayload;
import im.zhaojun.zfile.module.storage.model.enums.UploadConflictStrategyEnum;
import im.zhaojun.zfile.module.storage.model.param.AliyunParam;
import im.zhaojun.zfile.module.storage.service.upload.UploadConflictStrategyContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.CompleteMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class AliyunServiceImplTest {

    @TempDir
    Path directory;

    @ParameterizedTest
    @EnumSource(UploadConflictStrategyEnum.class)
    @DisplayName("OSS 上传使用原生条件头，条件写入冲突时保留原内容，覆盖策略允许替换")
    void uploadFile_preservesConflictStrategy(UploadConflictStrategyEnum strategy) throws Exception {
        AtomicReference<String> stored = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                String content = new String(exchange.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                String error = null;
                int status = 200;
                if (exchange.getRequestHeaders().containsKey("If-None-Match")) {
                    error = "NotImplemented";
                    status = 400;
                } else if ("true".equals(exchange.getRequestHeaders().getFirst("x-oss-forbid-overwrite"))
                        && stored.get() != null) {
                    error = "FileAlreadyExists";
                    status = 409;
                } else {
                    stored.set(content);
                }
                byte[] response = error == null ? new byte[0]
                        : ("<Error><Code>" + error + "</Code></Error>").getBytes(java.nio.charset.StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(status, response.length == 0 ? -1 : response.length);
                exchange.getResponseBody().write(response);
            }
        });
        server.start();
        try (S3Client client = S3Client.builder()
                .region(Region.of("oss"))
                .endpointOverride(URI.create("http://127.0.0.1:" + server.getAddress().getPort()))
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
                .serviceConfiguration(S3Configuration.builder().chunkedEncodingEnabled(false).build())
                .overrideConfiguration(config -> config.apiCallTimeout(Duration.ofSeconds(10)))
                .build();
             var root = StorageContextFlag.ROOT_IO.enter();
             var conflict = UploadConflictStrategyContext.use(strategy)) {
            AliyunServiceImpl service = new ConfiguredAliyunService(client);
            Path file = Files.writeString(directory.resolve("upload.txt"), "original");
            try (var input = new ResettableFileInputStream(file)) {
                service.uploadFile("/upload.txt", input, Files.size(file));
            }
            assertEquals("original", stored.get());
            Files.writeString(file, "replacement");
            try (var input = new ResettableFileInputStream(file)) {
                if (strategy == UploadConflictStrategyEnum.OVERWRITE) {
                    service.uploadFile("/upload.txt", input, Files.size(file));
                    assertEquals("replacement", stored.get());
                } else {
                    S3Exception error = assertThrows(S3Exception.class,
                            () -> service.uploadFile("/upload.txt", input, Files.size(file)));
                    assertEquals(409, error.statusCode());
                    assertEquals("FileAlreadyExists", error.awsErrorDetails().errorCode());
                    assertEquals("original", stored.get());
                }
            }
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("OSS 分片合并使用原生禁止覆盖头")
    void completeMultipartUpload_usesOssCondition() {
        S3Client client = mock(S3Client.class);
        AliyunServiceImpl service = new ConfiguredAliyunService(client);
        S3MultipartTokenPayload payload = new S3MultipartTokenPayload();
        payload.setBucket("bucket");
        payload.setKey("upload.txt");
        payload.setUploadId("upload-id");
        payload.setFailIfExists(true);

        service.completeMultipartUpload(payload, List.of());

        ArgumentCaptor<CompleteMultipartUploadRequest> request = ArgumentCaptor.forClass(CompleteMultipartUploadRequest.class);
        verify(client).completeMultipartUpload(request.capture());
        assertNull(request.getValue().ifNoneMatch());
        assertEquals(List.of("true"), request.getValue().overrideConfiguration().orElseThrow()
                .headers().get("x-oss-forbid-overwrite"));
    }

    @Test
    @DisplayName("OSS 单请求直传签名携带原生禁止覆盖头")
    void getUploadUrl_signsOssCondition() {
        try (S3Presigner presigner = S3Presigner.builder().region(Region.of("oss"))
                .endpointOverride(URI.create("https://oss.example.test"))
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
                .build();
             var root = StorageContextFlag.ROOT_IO.enter();
             var conflict = UploadConflictStrategyContext.use(UploadConflictStrategyEnum.FAIL_ON_EXIST)) {
            ConfiguredAliyunService service = new ConfiguredAliyunService(mock(S3Client.class));
            service.configurePresigner(presigner);

            var config = JsonUtil.parseNode(service.getUploadUrl("/", "upload.txt", 3L));

            assertEquals("true", config.path("headers").path("x-oss-forbid-overwrite").asText());
            assertFalse(config.path("headers").has("if-none-match"));
            assertTrue(config.path("uploadUrl").asText().contains("x-oss-forbid-overwrite"));
        }
    }

    private static class ConfiguredAliyunService extends AliyunServiceImpl {

        void configurePresigner(S3Presigner presigner) {
            s3Presigner = presigner;
            multipartUploadReady = false;
        }

        ConfiguredAliyunService(S3Client client) {
            s3ClientNew = client;
            param = JsonUtil.parseObject("{\"bucketName\":\"bucket\",\"basePath\":\"/\"}", AliyunParam.class);
        }

    }

}