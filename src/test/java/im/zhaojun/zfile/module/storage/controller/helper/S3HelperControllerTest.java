package im.zhaojun.zfile.module.storage.controller.helper;

import com.sun.net.httpserver.HttpServer;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.storage.model.dto.ZFileCORSRule;
import im.zhaojun.zfile.module.storage.model.request.GetS3BucketListRequest;
import im.zhaojun.zfile.module.storage.model.request.GetS3CorsListRequest;
import im.zhaojun.zfile.module.storage.model.result.S3BucketNameResult;
import im.zhaojun.zfile.module.storage.service.NetworkProxyService;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import software.amazon.awssdk.core.exception.ApiCallTimeoutException;
import software.amazon.awssdk.core.interceptor.Context;
import software.amazon.awssdk.core.interceptor.ExecutionAttributes;
import software.amazon.awssdk.core.interceptor.ExecutionInterceptor;
import software.amazon.awssdk.http.SdkHttpRequest;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.S3Exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("S3 编辑期辅助接口")
class S3HelperControllerTest {

    @Nested
    @DisplayName("厂商连接参数")
    class ProviderConnectionTest {

        private S3HelperController controller;

        private NetworkProxyService proxyService;

        private SdkHttpRequest sentRequest;

        @BeforeEach
        void setUp() {
            proxyService = mock(NetworkProxyService.class);
            when(proxyService.resolveProxyConfig(12)).thenReturn(ProxyConfig.disabled());
            controller = new S3HelperController(proxyService);
        }

        @ParameterizedTest
        @CsvSource({"cn-nb2.rains3.com,https", "https://cn-nb2.rains3.com,https", "http://cn-nb2.rains3.com,http"})
        @DisplayName("获取 Bucket 使用传入的协议、地域和代理")
        void buildS3Client_connectionParams_listBucketsUsesSettings(String endPoint, String scheme) {
            try (S3Client client = buildClient(endPoint, "https", "us-east-2", "path-style")) {
                assertThatThrownBy(client::listBuckets).isInstanceOf(IllegalStateException.class)
                        .hasMessage("request captured before send");

                assertConnection(scheme, "cn-nb2.rains3.com", "/", "us-east-2");
                verify(proxyService).resolveProxyConfig(12);
            }
        }

        @ParameterizedTest
        @CsvSource({"cn-nb2.rains3.com,https", "https://cn-nb2.rains3.com,https", "http://cn-nb2.rains3.com,http"})
        @DisplayName("读取 CORS 使用传入的协议、地域与路径风格")
        void buildS3Client_connectionParams_getCorsUsesSettings(String endPoint, String scheme) {
            try (S3Client client = buildClient(endPoint, "https", "us-east-2", "path-style")) {
                assertThatThrownBy(() -> client.getBucketCors(builder -> builder.bucket("test-bucket")))
                        .isInstanceOf(IllegalStateException.class).hasMessage("request captured before send");

                assertConnection(scheme, "cn-nb2.rains3.com", "/test-bucket", "us-east-2");
                assertThat(sentRequest.rawQueryParameters()).containsKey("cors");
            }
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = "bucket-virtual-hosting")
        @DisplayName("未指定协议时保留 HTTP 默认值，虚拟主机风格遵循请求参数")
        void buildS3Client_defaultScheme_preservesConnection(String pathStyle) {
            GetS3CorsListRequest request = new GetS3CorsListRequest();
            try (S3Client client = buildClient("s3.example.test", request.getEndPointScheme(), "main", pathStyle)) {
                assertThatThrownBy(() -> client.getBucketCors(builder -> builder.bucket("test-bucket")))
                        .isInstanceOf(IllegalStateException.class).hasMessage("request captured before send");

                assertConnection("http", "test-bucket.s3.example.test", "", "main");
            }
        }

        private S3Client buildClient(String endPoint, String scheme, String region, String pathStyle) {
            // 在签名完成后截取 SDK 请求并阻止真实出站。
            ExecutionInterceptor capture = new ExecutionInterceptor() {

                @Override
                public void beforeTransmission(Context.BeforeTransmission context, ExecutionAttributes attributes) {
                    sentRequest = context.httpRequest();
                    throw new IllegalStateException("request captured before send");
                }

            };
            return ReflectionTestUtils.invokeMethod(controller, "buildS3Client",
                    "test-access-key", "test-secret-key", endPoint, scheme, region, pathStyle, 12,
                    new ExecutionInterceptor[]{capture});
        }

        private void assertConnection(String protocol, String host, String path, String region) {
            assertThat(sentRequest.protocol()).isEqualTo(protocol);
            assertThat(sentRequest.host()).isEqualTo(host);
            assertThat(sentRequest.encodedPath()).isEqualTo(path);
            String authorization = sentRequest.firstMatchingHeader("Authorization").orElseThrow();
            String scope = authorization.split("Credential=test-access-key/")[1].split(",")[0];
            assertThat(scope.split("/")[1]).isEqualTo(region);
        }

    }

    @Nested
    @DisplayName("面向本机 S3 服务的接口行为")
    class LocalEndpointTest {

        private static final String LIST_BUCKETS_XML = """
                <?xml version="1.0" encoding="UTF-8"?>
                <ListAllMyBucketsResult xmlns="http://s3.amazonaws.com/doc/2006-03-01/">
                  <Owner><ID>owner</ID><DisplayName>owner</DisplayName></Owner>
                  <Buckets>
                    <Bucket><Name>aws-bucket</Name><CreationDate>2024-01-02T03:04:05.000Z</CreationDate>
                      <BucketRegion>eu-west-1</BucketRegion></Bucket>
                    <Bucket><Name>cos-bucket</Name><CreationDate>2024-02-03T04:05:06.000Z</CreationDate>
                      <Location>ap-guangzhou</Location></Bucket>
                    <Bucket><Name>plain-bucket</Name><CreationDate>2024-03-04T05:06:07.000Z</CreationDate></Bucket>
                    <Bucket><Name>both-bucket</Name><CreationDate>2024-04-05T06:07:08.000Z</CreationDate>
                      <BucketRegion>us-east-2</BucketRegion><Location>ignored-location</Location></Bucket>
                  </Buckets>
                </ListAllMyBucketsResult>""";

        private static final String CORS_XML = """
                <?xml version="1.0" encoding="UTF-8"?>
                <CORSConfiguration xmlns="http://s3.amazonaws.com/doc/2006-03-01/">
                  <CORSRule>
                    <ID>rule-1</ID>
                    <AllowedMethod>GET</AllowedMethod><AllowedMethod>PUT</AllowedMethod>
                    <AllowedOrigin>https://a.example.com</AllowedOrigin>
                    <AllowedHeader>*</AllowedHeader>
                    <ExposeHeader>ETag</ExposeHeader>
                    <MaxAgeSeconds>3000</MaxAgeSeconds>
                  </CORSRule>
                </CORSConfiguration>""";

        private HttpServer server;

        private final AtomicReference<String> requestLine = new AtomicReference<>();

        private final AtomicReference<String> authorization = new AtomicReference<>();

        private int responseStatus;

        private String responseBody;

        private S3HelperController controller;

        private NetworkProxyService proxyService;

        @BeforeEach
        void setUp() throws IOException {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", exchange -> {
                requestLine.set(exchange.getRequestMethod() + " " + exchange.getRequestURI());
                authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
                byte[] body = responseBody.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/xml");
                exchange.sendResponseHeaders(responseStatus, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();

            proxyService = mock(NetworkProxyService.class);
            when(proxyService.resolveProxyConfig(null)).thenReturn(ProxyConfig.disabled());
            controller = new S3HelperController(proxyService);
        }

        @AfterEach
        void tearDown() {
            server.stop(0);
        }

        private String endpoint() {
            return "127.0.0.1:" + server.getAddress().getPort();
        }

        private GetS3BucketListRequest bucketRequest(String region) {
            GetS3BucketListRequest request = new GetS3BucketListRequest();
            request.setAccessKey("test-ak");
            request.setSecretKey("test-sk");
            request.setEndPoint(endpoint());
            request.setRegion(region);
            request.setPathStyle("path-style");
            return request;
        }

        private GetS3CorsListRequest corsRequest() {
            GetS3CorsListRequest request = new GetS3CorsListRequest();
            request.setAccessKey("test-ak");
            request.setSecretKey("test-sk");
            request.setEndPoint(endpoint());
            request.setRegion("us-east-1");
            request.setPathStyle("path-style");
            request.setBucketName("my-bucket");
            return request;
        }

        private String signedRegion() {
            return authorization.get().split("Credential=test-ak/")[1].split(",")[0].split("/")[1];
        }

        @Test
        @DisplayName("列出 Bucket 时使用请求中的协议补全接入点、区域签名，并以 SDK 区域优先、原始 XML 的 Location 兜底")
        void getBucketNames_shouldResolveRegions() {
            responseStatus = 200;
            responseBody = LIST_BUCKETS_XML;

            AjaxJson<List<S3BucketNameResult>> result = controller.getBucketNames(bucketRequest("cn-test-1"));

            assertEquals("GET /", requestLine.get());
            assertEquals("cn-test-1", signedRegion());
            List<S3BucketNameResult> buckets = result.getData();
            assertEquals(List.of("aws-bucket", "cos-bucket", "plain-bucket", "both-bucket"),
                    buckets.stream().map(S3BucketNameResult::getName).toList());
            assertEquals("eu-west-1", buckets.get(0).getRegion());
            assertEquals("ap-guangzhou", buckets.get(1).getRegion());
            assertNull(buckets.get(2).getRegion());
            assertEquals("us-east-2", buckets.get(3).getRegion());
            assertEquals(java.time.Instant.parse("2024-01-02T03:04:05Z").toEpochMilli(),
                    buckets.get(0).getDate().getTime());
        }

        @Test
        @DisplayName("服务端拒绝时包装为系统异常并保留 S3 原始异常")
        void getBucketNames_accessDenied_shouldWrapCause() {
            responseStatus = 403;
            responseBody = "<Error><Code>AccessDenied</Code><Message>denied</Message></Error>";

            SystemException ex = assertThrows(SystemException.class, () -> controller.getBucketNames(bucketRequest("us-east-1")));

            assertTrue(ex.getMessage().contains("获取 Bucket 列表失败"));
            S3Exception cause = assertInstanceOf(S3Exception.class, ex.getCause());
            assertEquals(403, cause.statusCode());
            assertTrue(ex.getMessage().contains("denied"), ex.getMessage());
        }

        @Test
        @DisplayName("网络代理不存在时原样抛出代理不存在的业务异常")
        void getBucketNames_proxyNotFound_keepsBizException() {
            when(proxyService.resolveProxyConfig(null))
                    .thenThrow(new BizException(ErrorCode.BIZ_NETWORK_PROXY_NOT_FOUND));

            BizException ex = assertThrows(BizException.class, () -> controller.getBucketNames(bucketRequest("us-east-1")));

            assertEquals(ErrorCode.BIZ_NETWORK_PROXY_NOT_FOUND.getCode(), ex.getCode());
        }

        @Test
        @DisplayName("读取跨域配置时返回规则并按路径风格请求 cors 子资源")
        void getCorsConfig_shouldReturnRules() {
            responseStatus = 200;
            responseBody = CORS_XML;

            List<ZFileCORSRule> rules = controller.getCorsConfig(corsRequest()).getData();

            assertEquals("GET /my-bucket?cors", requestLine.get());
            assertEquals(1, rules.size());
            ZFileCORSRule rule = rules.getFirst();
            assertEquals("rule-1", rule.getId());
            assertEquals(List.of("GET", "PUT"), rule.getAllowedMethods());
            assertEquals(List.of("https://a.example.com"), rule.getAllowedOrigins());
            assertEquals(List.of("*"), rule.getAllowedHeaders());
            assertEquals(List.of("ETag"), rule.getExposedHeaders());
            assertEquals(3000, rule.getMaxAgeSeconds());
        }

        @Test
        @DisplayName("未配置跨域（404）时返回空列表")
        void getCorsConfig_notConfigured_shouldReturnEmptyList() {
            responseStatus = 404;
            responseBody = "<Error><Code>NoSuchCORSConfiguration</Code><Message>none</Message></Error>";

            assertTrue(controller.getCorsConfig(corsRequest()).getData().isEmpty());
        }

        @Test
        @DisplayName("其他 S3 错误包装为系统异常并带上服务端消息")
        void getCorsConfig_forbidden_shouldWrapWithMessage() {
            responseStatus = 403;
            responseBody = "<Error><Code>AccessDenied</Code><Message>no cors permission</Message></Error>";

            SystemException ex = assertThrows(SystemException.class, () -> controller.getCorsConfig(corsRequest()));

            assertTrue(ex.getMessage().startsWith("获取跨域设置失败: "));
            assertTrue(ex.getMessage().contains("no cors permission"));
            assertInstanceOf(S3Exception.class, ex.getCause());
        }

        @Test
        @DisplayName("无法连接 S3 服务时包装为自动获取失败的系统异常")
        void getCorsConfig_connectionRefused_shouldWrapNonS3Failure() throws IOException {
            int closedPort;
            try (ServerSocket socket = new ServerSocket(0, 0, InetAddress.getLoopbackAddress())) {
                closedPort = socket.getLocalPort();
            }
            GetS3CorsListRequest request = corsRequest();
            request.setEndPoint("127.0.0.1:" + closedPort);

            SystemException ex = assertThrows(SystemException.class, () -> controller.getCorsConfig(request));

            assertTrue(ex.getMessage().startsWith("自动获取跨域设置失败: "));
        }

        @Test
        @Timeout(30)
        @DisplayName("S3 服务接受连接后不响应时按存储源连接超时终止请求")
        void getBucketNames_serverNotResponding_shouldTimeout() throws IOException {
            try (ServerSocket silentServer = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
                GetS3BucketListRequest request = bucketRequest("us-east-1");
                request.setEndPoint("127.0.0.1:" + silentServer.getLocalPort());

                SystemException ex = assertThrows(SystemException.class, () -> controller.getBucketNames(request));

                assertInstanceOf(ApiCallTimeoutException.class, ex.getCause());
            }
        }

        @Test
        @DisplayName("接入点为 IP 且未指定区域时使用默认区域签名")
        void getBucketNames_ipEndpointWithoutRegion_shouldSignWithDefaultRegion() {
            responseStatus = 200;
            responseBody = LIST_BUCKETS_XML;

            controller.getBucketNames(bucketRequest(null));

            assertEquals("us-east-1", signedRegion());
        }

    }

}