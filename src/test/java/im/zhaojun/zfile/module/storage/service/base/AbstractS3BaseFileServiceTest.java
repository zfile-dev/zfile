package im.zhaojun.zfile.module.storage.service.base;

import tools.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.storage.context.StorageSourceContext;
import im.zhaojun.zfile.module.storage.extension.NoopStorageParamDefCustomizer;
import im.zhaojun.zfile.module.storage.model.bo.S3MultipartTokenPayload;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.UploadConflictStrategyEnum;
import im.zhaojun.zfile.module.storage.model.param.S3BaseParam;
import im.zhaojun.zfile.module.storage.model.param.S3Param;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.NetworkProxyService;
import im.zhaojun.zfile.module.storage.service.impl.AliyunServiceImpl;
import im.zhaojun.zfile.module.storage.service.impl.HuaweiServiceImpl;
import im.zhaojun.zfile.module.storage.service.impl.QiniuServiceImpl;
import im.zhaojun.zfile.module.storage.service.impl.S3ServiceImpl;
import im.zhaojun.zfile.module.storage.service.impl.TencentServiceImpl;
import im.zhaojun.zfile.module.storage.service.upload.UploadConflictStrategyContext;
import im.zhaojun.zfile.testutil.SpringUtilTestSupport;
import im.zhaojun.zfile.testutil.StorageSourceContextTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.S3Object;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

import java.io.IOException;
import java.io.ByteArrayInputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * AbstractS3BaseFileService 测试类。
 */
@DisplayName("AbstractS3BaseFileService 测试")
class AbstractS3BaseFileServiceTest {

    @Nested
    @DisplayName("浏览器直传签名")
    class UploadSigningTest {

        private AbstractS3BaseFileService<S3Param> service;

        private StorageContextFlag.Scope rootIoScope;

        @BeforeEach
        void setUp() {
            S3Param param = mock(S3Param.class);
            when(param.getBucketName()).thenReturn("test-bucket");
            when(param.getBasePath()).thenReturn("/");
            when(param.getCorsConfigList()).thenReturn("[]");
            service = new S3ServiceImpl();
            service.param = param;
            service.s3ClientNew = mock(S3Client.class);
            service.setUploadCors();
            rootIoScope = StorageContextFlag.ROOT_IO.enter();
        }

        @AfterEach
        void tearDown() {
            rootIoScope.close();
            service.destroy();
        }

        private void initPresigner(boolean pathStyle) {
            service.s3Presigner = service.buildS3Presigner(URI.create("https://s3.example.test"),
                    Region.of("main"), StaticCredentialsProvider.create(
                            AwsBasicCredentials.create("test-access-key", "test-secret-key")), pathStyle);
        }

        @ParameterizedTest
        @CsvSource({
                "false, report.txt, text/plain",
                "true, report.txt, text/plain",
                "false, archive.unknown, application/octet-stream",
                "true, archive.unknown, application/octet-stream"
        })
        @DisplayName("空 CORS 配置走非分片且返回签名使用的 Content-Type")
        void getUploadUrl_emptyCors_returnsSignedContentType(boolean pathStyle, String name, String contentType) {
            initPresigner(pathStyle);

            JsonNode config = JsonUtil.parseObject(service.getUploadUrl("/docs", name, 7L), JsonNode.class);

            assertThat(config.path("mode").asText()).isEqualTo("s3-single");
            assertThat(config.path("headers").path("content-type").asText()).isEqualTo(contentType);
            assertThat(config.path("headers").size()).isEqualTo(1);
            assertThat(signedHeaders(config.path("uploadUrl").asText()))
                    .isEqualTo("content-length;content-type;host");
            URI uploadUri = URI.create(config.path("uploadUrl").asText());
            assertThat(uploadUri.getHost()).isEqualTo(pathStyle ? "s3.example.test" : "test-bucket.s3.example.test");
            assertThat(uploadUri.getPath()).isEqualTo((pathStyle ? "/test-bucket" : "") + "/docs/" + name);
            verifyNoInteractions(service.s3ClientNew);
        }

        @Test
        @DisplayName("条件上传同时返回 Content-Type 和 If-None-Match 签名头")
        void getUploadUrl_conditionalCreate_returnsBothSignedHeaders() {
            initPresigner(false);

            try (var ignored = UploadConflictStrategyContext.use(UploadConflictStrategyEnum.FAIL_ON_EXIST)) {
                JsonNode config = JsonUtil.parseObject(service.getUploadUrl("/", "image.png", 35362L), JsonNode.class);

                assertThat(config.path("headers").path("content-type").asText()).isEqualTo("image/png");
                assertThat(config.path("headers").path("if-none-match").asText()).isEqualTo("*");
                assertThat(config.path("headers").size()).isEqualTo(2);
                assertThat(config.path("failIfExists").asBoolean()).isTrue();
                assertThat(signedHeaders(config.path("uploadUrl").asText()))
                        .isEqualTo("content-length;content-type;host;if-none-match");
            }
        }

        @Test
        @DisplayName("零字节上传保留 Content-Type 且不下发浏览器禁止设置的头")
        void getUploadUrl_emptyFile_returnsBrowserSettableHeaders() {
            initPresigner(false);

            JsonNode config = JsonUtil.parseObject(service.getUploadUrl("/", "empty.txt", 0L), JsonNode.class);

            assertThat(config.path("headers").path("content-type").asText()).isEqualTo("text/plain");
            assertThat(config.path("headers").has("host")).isFalse();
            assertThat(config.path("headers").has("content-length")).isFalse();
        }

        @ParameterizedTest
        @CsvSource({
                "false, docs/image.png, 7, image/png",
                "true, docs/image.png, 7, image/png",
                "false, docs/report.txt, 7, text/plain",
                "true, docs/report.txt, 7, text/plain",
                "false, docs/archive.unknown, 7, application/octet-stream",
                "true, docs/archive.unknown, 7, application/octet-stream",
                "false, docs/empty.png, 0, image/png",
                "true, docs/empty.png, 0, image/png"
        })
        @DisplayName("分片签名包含按目标文件名确定的 Content-Type")
        void signPart_knownLength_returnsSignedContentType(boolean pathStyle, String key, Long size, String contentType) {
            initPresigner(pathStyle);
            S3MultipartTokenPayload payload = new S3MultipartTokenPayload();
            payload.setBucket("test-bucket");
            payload.setKey(key);
            payload.setUploadId("test-upload-id");

            var request = service.signPart(payload, 1, size);

            assertThat(signedHeaders(request.url().toExternalForm())).isEqualTo("content-length;content-type;host");
            assertThat(request.signedHeaders().get("content-type")).containsExactly(contentType);
            assertThat(request.signedHeaders().get("content-length")).containsExactly(String.valueOf(size));
            assertThat(request.httpRequest().firstMatchingHeader("Content-Type")).contains(contentType);
            verifyNoInteractions(service.s3ClientNew);
        }

        private String signedHeaders(String url) {
            String encodedHeaders = UriComponentsBuilder.fromUriString(url).build()
                    .getQueryParams().getFirst("X-Amz-SignedHeaders");
            return UriUtils.decode(encodedHeaders, StandardCharsets.UTF_8);
        }

    }

    @Nested
    @DisplayName("未配置区域时按接入点推断")
    class RegionDerivationTest {

        @ParameterizedTest
        @CsvSource({
                "https://s3.cn-north-1.amazonaws.com, cn-north-1",
                "https://s3.ap-southeast-1.amazonaws.com:443, ap-southeast-1",
                "https://oss-cn-hangzhou.aliyuncs.com, aliyuncs",
                "http://minio.internal.example.com:9000, internal"
        })
        @DisplayName("域名接入点取第二段作为区域")
        void hostname_usesSecondLabel(String endPoint, String expected) {
            assertThat(AbstractS3BaseFileService.deriveRegionFromEndpoint(endPoint)).isEqualTo(expected);
        }

        @ParameterizedTest
        @CsvSource({
                "http://127.0.0.1:9000",
                "https://10.0.0.5",
                "192.168.1.20:9000",
                "http://localhost:9000"
        })
        @DisplayName("IPv4 与无点号主机名无法推断区域")
        void ipOrDotlessHost_returnsNull(String endPoint) {
            assertThat(AbstractS3BaseFileService.deriveRegionFromEndpoint(endPoint)).isNull();
        }

        @ParameterizedTest
        @CsvSource({
                "http://127.0.0.1:9000, , us-east-1",
                "https://s3.cn-north-1.amazonaws.com, , cn-north-1",
                "http://127.0.0.1:9000, eu-west-3, eu-west-3"
        })
        @DisplayName("初始化存储源后预签名链接使用的区域")
        void init_presignedUrlCarriesResolvedRegion(String endPoint, String region, String expectedRegion) {
            S3Param param = mock(S3Param.class);
            when(param.getEndPoint()).thenReturn(endPoint);
            when(param.getRegion()).thenReturn(region);
            when(param.getPathStyle()).thenReturn("path-style");
            when(param.getAccessKey()).thenReturn("test-ak");
            when(param.getSecretKey()).thenReturn("test-sk");
            when(param.getBucketName()).thenReturn("test-bucket");
            when(param.getBasePath()).thenReturn("/");
            when(param.getCorsConfigList()).thenReturn("[]");
            when(param.isPrivate()).thenReturn(true);
            S3ServiceImpl service = new S3ServiceImpl();
            service.param = param;
            NetworkProxyService proxyService = mock(NetworkProxyService.class);
            when(proxyService.resolveProxyConfig(any())).thenReturn(ProxyConfig.disabled());
            ReflectionTestUtils.setField(service, "networkProxyService", proxyService);
            service.init();
            try {
                String url = service.getDownloadUrl("/a.txt");

                assertThat(UriUtils.decode(url, StandardCharsets.UTF_8))
                        .contains("X-Amz-Credential=test-ak/")
                        .contains("/" + expectedRegion + "/s3/aws4_request");
            } finally {
                service.destroy();
            }
        }

    }

    @Nested
    @DisplayName("初始化下载签名器")
    class DownloadPresignerInitTest {

        @Test
        @DisplayName("配置域名时下载签名以域名为主机，上传签名仍使用接入点")
        void init_domainConfigured_signsDownloadWithDomain() {
            S3Param param = mock(S3Param.class);
            when(param.getEndPoint()).thenReturn("https://s3.example.test");
            when(param.getRegion()).thenReturn("main");
            when(param.getPathStyle()).thenReturn("path-style");
            when(param.getDomain()).thenReturn("https://cdn.example.test");
            when(param.getAccessKey()).thenReturn("test-ak");
            when(param.getSecretKey()).thenReturn("test-sk");
            when(param.getCorsConfigList()).thenReturn("[]");
            S3ServiceImpl service = new S3ServiceImpl();
            service.param = param;
            NetworkProxyService proxyService = mock(NetworkProxyService.class);
            when(proxyService.resolveProxyConfig(any())).thenReturn(ProxyConfig.disabled());
            ReflectionTestUtils.setField(service, "networkProxyService", proxyService);
            service.init();
            try {
                GetObjectPresignRequest request = GetObjectPresignRequest.builder()
                        .getObjectRequest(builder -> builder.bucket("test-bucket").key("a.txt"))
                        .signatureDuration(Duration.ofMinutes(1))
                        .build();

                assertThat(service.s3PresignerDownload.presignGetObject(request).url().getHost())
                        .isEqualTo("cdn.example.test");
                assertThat(service.s3Presigner.presignGetObject(request).url().getHost())
                        .isEqualTo("s3.example.test");
            } finally {
                service.destroy();
            }
        }

    }

    @Nested
    @DisplayName("aws-chunked 分块编码开关")
    class ChunkedEncodingTest {

        private HttpServer server;

        private final AtomicReference<String> contentEncoding = new AtomicReference<>();

        private final AtomicReference<byte[]> receivedContent = new AtomicReference<>();

        private Object previousBeanFactory;

        private StorageContextFlag.Scope rootIoScope;

        private AbstractS3BaseFileService<?> service;

        @BeforeEach
        void setUp() throws IOException {
            previousBeanFactory = SpringUtilTestSupport.install(new NoopStorageParamDefCustomizer());
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", exchange -> {
                contentEncoding.set(exchange.getRequestHeaders().getFirst("Content-Encoding"));
                receivedContent.set(exchange.getRequestBody().readAllBytes());
                exchange.sendResponseHeaders(200, -1);
                exchange.close();
            });
            server.start();
            rootIoScope = StorageContextFlag.ROOT_IO.enter();
        }

        @AfterEach
        void tearDown() {
            rootIoScope.close();
            server.stop(0);
            SpringUtilTestSupport.restore(previousBeanFactory);
        }

        static Stream<Arguments> cases() {
            Supplier<AbstractS3BaseFileService<?>> tencent = TencentServiceImpl::new;
            Supplier<AbstractS3BaseFileService<?>> aliyun = AliyunServiceImpl::new;
            Supplier<AbstractS3BaseFileService<?>> s3 = S3ServiceImpl::new;
            Supplier<AbstractS3BaseFileService<?>> huawei = HuaweiServiceImpl::new;
            Supplier<AbstractS3BaseFileService<?>> qiniu = QiniuServiceImpl::new;
            Map<String, String> tencentConfig = Map.of("secretId", "test-ak");
            Map<String, String> aliyunConfig = Map.of("accessKey", "test-ak");
            Map<String, String> s3Config = Map.of("accessKey", "test-ak", "region", "us-east-1", "pathStyle", "path-style");
            return Stream.of(
                    Arguments.of("腾讯云未配置时不使用", tencent, tencentConfig, null, null),
                    Arguments.of("阿里云未配置时不使用", aliyun, aliyunConfig, null, null),
                    Arguments.of("阿里云手动开启时使用", aliyun, aliyunConfig, "true", "aws-chunked"),
                    Arguments.of("华为未配置时不使用", huawei, aliyunConfig, null, null),
                    Arguments.of("七牛未配置时不使用", qiniu, aliyunConfig, null, null),
                    Arguments.of("华为手动开启时使用", huawei, aliyunConfig, "true", "aws-chunked"),
                    Arguments.of("七牛手动开启时使用", qiniu, aliyunConfig, "true", "aws-chunked"),
                    Arguments.of("S3 未配置时使用", s3, s3Config, null, "aws-chunked"),
                    Arguments.of("S3 手动关闭时不使用", s3, s3Config, "false", null));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("cases")
        @DisplayName("新建文件夹和代理上传按存储源配置使用编码，普通请求保持内容完整")
        void newFolder_contentEncodingFollowsSetting(String caseName, Supplier<AbstractS3BaseFileService<?>> serviceFactory,
                                                     Map<String, String> typeConfig, String chunkedEncodingEnabled, String expectedContentEncoding) throws Exception {
            Map<String, String> values = new HashMap<>(typeConfig);
            values.putAll(Map.of("secretKey", "test-sk", "endPoint", "127.0.0.1:" + server.getAddress().getPort(),
                    "endPointScheme", "http", "bucketName", "test-bucket", "corsConfigList", "[]"));
            if (chunkedEncodingEnabled != null) {
                values.put("chunkedEncodingEnabled", chunkedEncodingEnabled);
            }
            service = serviceFactory.get();
            initWithStoredConfig(service, values, initialized -> {
                assertThat(service.newFolder("/", "dir")).isTrue();
                assertThat(contentEncoding.get()).isEqualTo(expectedContentEncoding);

                byte[] content = "代理上传内容".getBytes(StandardCharsets.UTF_8);
                try (var input = new ByteArrayInputStream(content)) {
                    service.uploadFile("/upload.txt", input, (long) content.length);
                }
                assertThat(contentEncoding.get()).isEqualTo(expectedContentEncoding);
                if (expectedContentEncoding == null) {
                    assertThat(receivedContent.get()).containsExactly(content);
                }
                return null;
            });
        }

        private <P extends S3BaseParam> void initWithStoredConfig(AbstractS3BaseFileService<P> target, Map<String, String> values,
                StorageSourceContext.TempStorageAction<Void> action) throws Exception {
            NetworkProxyService proxyService = mock(NetworkProxyService.class);
            when(proxyService.resolveProxyConfig(null)).thenReturn(ProxyConfig.disabled());
            ReflectionTestUtils.setField(target, "networkProxyService", proxyService);
            List<StorageSourceConfig> configs = values.entrySet().stream().map(entry -> {
                StorageSourceConfig config = new StorageSourceConfig();
                config.setName(entry.getKey());
                config.setValue(entry.getValue());
                return config;
            }).toList();
            SpringUtilTestSupport.install(new NoopStorageParamDefCustomizer(), target);
            try (var ignored = StorageSourceContextTestSupport.useStorageTypes(target)) {
                StorageSourceContext.executeWithTempConfig(target.getStorageTypeEnum(), configs,
                        StorageSourceContext.nextTempStorageId(), action);
            }
        }

    }

    @Nested
    @DisplayName("getFileItem 文件夹检测")
    class GetFileItemFolderTest {

        private S3ServiceImpl newService(S3Client s3Client) {
            return newService(s3Client, "");
        }

        private S3ServiceImpl newService(S3Client s3Client, String basePath) {
            S3Param param = mock(S3Param.class);
            when(param.getBucketName()).thenReturn("test-bucket");
            when(param.getBasePath()).thenReturn(basePath);
            // 公开 + 自定义域名: FILE 分支的 getDownloadUrl 走域名直链, 绕开 presigner
            when(param.getDomain()).thenReturn("https://cdn.example.test");

            S3ServiceImpl service = new S3ServiceImpl();
            service.param = param;
            service.s3ClientNew = s3Client;
            return service;
        }

        private FileItemResult callGetFileItem(S3ServiceImpl service, String path) {
            // 短路 getCurrentUserBasePath() 返回 "/"，避免触达真实用户上下文
            try (StorageContextFlag.Scope ignored = StorageContextFlag.ROOT_IO.enter()) {
                return service.getFileItem(path);
            }
        }

        private ListObjectsV2Response oneObject(String key) {
            return ListObjectsV2Response.builder()
                    .contents(S3Object.builder().key(key).build())
                    .build();
        }

        private ListObjectsV2Request captureListRequest(S3Client s3Client) {
            ArgumentCaptor<ListObjectsV2Request> captor = ArgumentCaptor.forClass(ListObjectsV2Request.class);
            verify(s3Client).listObjectsV2(captor.capture());
            return captor.getValue();
        }

        @Test
        @DisplayName("headObject 命中对象时返回 FILE")
        void headObjectHit_returnsFile() {
            S3Client s3Client = mock(S3Client.class);
            when(s3Client.headObject(any(HeadObjectRequest.class)))
                    .thenReturn(software.amazon.awssdk.services.s3.model.HeadObjectResponse.builder()
                            .contentLength(123L)
                            .lastModified(java.time.Instant.EPOCH)
                            .build());

            FileItemResult result = callGetFileItem(newService(s3Client), "/docs/a.txt");

            assertThat(result).isNotNull();
            assertThat(result.getType()).isEqualTo(FileTypeEnum.FILE);
            assertThat(result.getName()).isEqualTo("a.txt");
            assertThat(result.getSize()).isEqualTo(123L);
        }

        @Test
        @DisplayName("headObject 抛 NoSuchKey 但前缀下有对象时返回 FOLDER, 且探测请求契约正确")
        void noSuchKeyButPrefixHasObjects_returnsFolder() {
            S3Client s3Client = mock(S3Client.class);
            when(s3Client.headObject(any(HeadObjectRequest.class)))
                    .thenThrow(NoSuchKeyException.builder().build());
            when(s3Client.listObjectsV2(any(ListObjectsV2Request.class)))
                    .thenReturn(oneObject("docs/sub/child.txt"));

            FileItemResult result = callGetFileItem(newService(s3Client), "/docs/sub");

            assertThat(result).isNotNull();
            assertThat(result.getType()).isEqualTo(FileTypeEnum.FOLDER);
            assertThat(result.getName()).isEqualTo("sub");
            assertThat(result.getPath()).isEqualTo("/docs");

            ListObjectsV2Request req = captureListRequest(s3Client);
            assertThat(req.bucket()).isEqualTo("test-bucket");
            assertThat(req.prefix()).isEqualTo("docs/sub/");
            assertThat(req.maxKeys()).isEqualTo(1);
        }

        @Test
        @DisplayName("尾斜杠路径规范化: 探测前缀不出现双斜杠, 文件夹名非空")
        void trailingSlashPath_normalizedSinglePrefix() {
            S3Client s3Client = mock(S3Client.class);
            when(s3Client.headObject(any(HeadObjectRequest.class)))
                    .thenThrow(NoSuchKeyException.builder().build());
            when(s3Client.listObjectsV2(any(ListObjectsV2Request.class)))
                    .thenReturn(oneObject("docs/sub/child.txt"));

            FileItemResult result = callGetFileItem(newService(s3Client), "/docs/sub/");

            assertThat(result).isNotNull();
            assertThat(result.getType()).isEqualTo(FileTypeEnum.FOLDER);
            assertThat(result.getName()).isEqualTo("sub");

            assertThat(captureListRequest(s3Client).prefix()).isEqualTo("docs/sub/");
        }

        @Test
        @DisplayName("探测前缀含 basePath 拼接口径")
        void prefixIncludesBasePath() {
            S3Client s3Client = mock(S3Client.class);
            when(s3Client.headObject(any(HeadObjectRequest.class)))
                    .thenThrow(NoSuchKeyException.builder().build());
            when(s3Client.listObjectsV2(any(ListObjectsV2Request.class)))
                    .thenReturn(oneObject("mybase/docs/sub/child.txt"));

            FileItemResult result = callGetFileItem(newService(s3Client, "mybase"), "/docs/sub");

            assertThat(result).isNotNull();
            assertThat(result.getType()).isEqualTo(FileTypeEnum.FOLDER);
            assertThat(captureListRequest(s3Client).prefix()).isEqualTo("mybase/docs/sub/");
        }

        @Test
        @DisplayName("通用 S3Exception 404 时同样回退为 FOLDER")
        void genericS3Exception404_returnsFolder() {
            S3Client s3Client = mock(S3Client.class);
            when(s3Client.headObject(any(HeadObjectRequest.class)))
                    .thenThrow((S3Exception) S3Exception.builder().statusCode(404).build());
            when(s3Client.listObjectsV2(any(ListObjectsV2Request.class)))
                    .thenReturn(oneObject("docs/sub/child.txt"));

            FileItemResult result = callGetFileItem(newService(s3Client), "/docs/sub");

            assertThat(result).isNotNull();
            assertThat(result.getType()).isEqualTo(FileTypeEnum.FOLDER);
        }

        @Test
        @DisplayName("headObject 抛 NoSuchKey 且前缀下无对象时返回 null")
        void noSuchKeyAndEmptyPrefix_returnsNull() {
            S3Client s3Client = mock(S3Client.class);
            when(s3Client.headObject(any(HeadObjectRequest.class)))
                    .thenThrow(NoSuchKeyException.builder().build());
            when(s3Client.listObjectsV2(any(ListObjectsV2Request.class)))
                    .thenReturn(ListObjectsV2Response.builder().build());

            FileItemResult result = callGetFileItem(newService(s3Client), "/docs/ghost");

            assertThat(result).isNull();
        }

        @Test
        @DisplayName("非 404 的 S3Exception(如 403) 透出, 不当作文件夹")
        void s3Exception403_propagates() {
            S3Client s3Client = mock(S3Client.class);
            when(s3Client.headObject(any(HeadObjectRequest.class)))
                    .thenThrow((S3Exception) S3Exception.builder().statusCode(403).build());

            S3ServiceImpl service = newService(s3Client);
            assertThatThrownBy(() -> callGetFileItem(service, "/docs/secret"))
                    .isInstanceOf(S3Exception.class);
        }

    }

}