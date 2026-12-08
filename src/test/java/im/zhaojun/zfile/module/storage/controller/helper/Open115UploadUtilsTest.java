package im.zhaojun.zfile.module.storage.controller.helper;

import com.sun.net.httpserver.HttpServer;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.storage.support.Open115ApiClient;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend.Recorded;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend.Reply;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.web.client.RestClient;
import software.amazon.awssdk.core.interceptor.Context;
import software.amazon.awssdk.http.ExecutableHttpRequest;
import software.amazon.awssdk.http.HttpExecuteRequest;
import software.amazon.awssdk.http.HttpExecuteResponse;
import software.amazon.awssdk.http.SdkHttpClient;
import software.amazon.awssdk.http.SdkHttpResponse;
import software.amazon.awssdk.http.SdkHttpMethod;
import software.amazon.awssdk.http.SdkHttpRequest;
import software.amazon.awssdk.services.s3.S3Client;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("115 上传工具")
class Open115UploadUtilsTest {

    private final Open115UploadUtils.OssHeaderInterceptor interceptor = new Open115UploadUtils.OssHeaderInterceptor();

    private SdkHttpRequest.Builder baseRequest() {
        return SdkHttpRequest.builder()
                .method(SdkHttpMethod.PUT)
                .uri(URI.create("https://oss.test/bucket/key"));
    }

    private SdkHttpRequest intercept(SdkHttpRequest request) {
        Context.ModifyHttpRequest context = mock(Context.ModifyHttpRequest.class);
        when(context.httpRequest()).thenReturn(request);
        return interceptor.modifyHttpRequest(context, null);
    }

    @Test
    @DisplayName("回调头去掉 S3 元数据前缀后以 OSS 原始头名发送")
    void callbackHeaders_areRenamedToOssNames() {
        SdkHttpRequest request = baseRequest()
                .putHeader("x-amz-meta-x-oss-callback", "cb")
                .putHeader("x-amz-meta-x-oss-callback-var", "var")
                .putHeader("x-amz-meta-other", "keep")
                .build();

        SdkHttpRequest result = intercept(request);

        assertEquals(Optional.of("cb"), result.firstMatchingHeader("x-oss-callback"));
        assertEquals(Optional.of("var"), result.firstMatchingHeader("x-oss-callback-var"));
        assertTrue(result.firstMatchingHeader("x-amz-meta-x-oss-callback").isEmpty());
        assertTrue(result.firstMatchingHeader("x-amz-meta-x-oss-callback-var").isEmpty());
        assertEquals(Optional.of("keep"), result.firstMatchingHeader("x-amz-meta-other"));
    }

    @Test
    @DisplayName("仅存在其中一个回调头时只改写该头")
    void onlyOneCallbackHeader_isRewrittenAlone() {
        SdkHttpRequest request = baseRequest().putHeader("x-amz-meta-x-oss-callback-var", "var").build();

        SdkHttpRequest result = intercept(request);

        assertEquals(Optional.of("var"), result.firstMatchingHeader("x-oss-callback-var"));
        assertTrue(result.firstMatchingHeader("x-oss-callback").isEmpty());
        assertTrue(result.firstMatchingHeader("x-amz-meta-x-oss-callback-var").isEmpty());
    }

    @Test
    @DisplayName("初始化响应的字段映射：二次验证参数与秒传取件码")
    void initResponse_mapsSignChallengeFields() {
        String json = "{\"state\":true,\"code\":0,\"data\":{\"status\":7,\"code\":701,\"sign_key\":\"k1\","
                + "\"sign_check\":\"0-1023\",\"pick_code\":\"pc\",\"callback\":[]}}";

        Open115UploadUtils.InitUploadResponse response =
                JsonUtil.parseObjectRequired(json, Open115UploadUtils.InitUploadResponse.class);
        Open115UploadUtils.InitUploadResponse.Data data = response.getData();

        assertEquals(7, data.status);
        assertEquals(701, data.code);
        assertEquals("k1", data.signKey);
        assertEquals("0-1023", data.signCheck);
        assertEquals("pc", data.pickCode);
    }

    @Test
    @DisplayName("正常上传初始化响应的回调为对象，缺失 data 时返回 null")
    void initResponse_callbackObjectAndMissingData() {
        String json = "{\"state\":true,\"data\":{\"status\":1,\"bucket\":\"b\",\"object\":\"o\","
                + "\"callback\":{\"callback\":\"cb\",\"callback_var\":\"cv\"}}}";

        Open115UploadUtils.InitUploadResponse.Data data =
                JsonUtil.parseObjectRequired(json, Open115UploadUtils.InitUploadResponse.class).getData();
        Open115UploadUtils.InitUploadResponse empty =
                JsonUtil.parseObjectRequired("{\"state\":false,\"code\":1}", Open115UploadUtils.InitUploadResponse.class);

        assertEquals("cb", data.getCallback().callback);
        assertEquals("cv", data.getCallback().callbackVar);
        assertEquals("b", data.bucket);
        assertNull(empty.getData());
    }

    @Nested
    @DisplayName("请求流程")
    class RequestFlowTest {

        private static final String INIT = "https://proapi.115.com/open/upload/init";

        private static final String GET_TOKEN = "https://proapi.115.com/open/upload/get_token";

        @TempDir
        Path tempDir;

        private ScriptedHttpBackend backend;

        private Open115ApiClient api;

        private Open115UploadUtils uploads;

        private final AtomicInteger tokenCalls = new AtomicInteger();

        private String bearer;

        @BeforeEach
        void setUp() {
            backend = new ScriptedHttpBackend();
            bearer = "at-" + UUID.randomUUID();
            RestClient rest = RestClient.builder().requestFactory(backend).build();
            api = new Open115ApiClient(() -> rest, () -> bearer, rejected -> {
                throw new AssertionError("意外的令牌刷新");
            });
            uploads = new Open115UploadUtils(api, endpoint -> {
                assertEquals("https", endpoint.getScheme());
                assertEquals("up-file.test", endpoint.getHost());
                return S3Client.builder().endpointOverride(URI.create("http://127.0.0.1:" + endpoint.getPort()));
            });
        }

        private File file(byte[] content) throws Exception {
            Path path = tempDir.resolve("f-" + System.nanoTime() + ".bin");
            Files.write(path, content);
            return path.toFile();
        }

        private static String sha1(byte[] content) throws Exception {
            return HexFormat.of().withUpperCase().formatHex(MessageDigest.getInstance("SHA-1").digest(content));
        }

        private static byte[] patterned(int length) {
            byte[] bytes = new byte[length];
            for (int i = 0; i < length; i++) {
                bytes[i] = (byte) (i * 31 + i / 7);
            }
            return bytes;
        }

        private static String initResponse(String dataJson) {
            return "{\"state\":true,\"code\":0,\"message\":\"\",\"data\":" + dataJson + "}";
        }

        private String upload(File file) throws Exception {
            return uploads.uploadFile(file, "name.bin", "123");
        }

        private Reply tokenReply(String endpoint) {
            tokenCalls.incrementAndGet();
            return Reply.ok("{\"state\":true,\"code\":0,\"data\":{\"endpoint\":\"" + endpoint
                    + "\",\"AccessKeyId\":\"AKID\",\"AccessKeySecret\":\"SECRET\",\"SecurityToken\":\"STS-TOKEN\","
                    + "\"Expiration\":\"" + Instant.now().plusSeconds(3600) + "\"}}");
        }

        @Test
        @DisplayName("秒传: 初始化请求带整文件 SHA-1、目标目录、大小与 Bearer 令牌，直接返回取件码且不取上传凭证")
        void fastUpload_returnsPickCodeWithoutToken() throws Exception {
            byte[] content = patterned(5000);
            backend.on("POST", INIT, initResponse("{\"status\":2,\"pick_code\":\"PC-FAST\",\"callback\":[]}"));

            String pickCode = upload(file(content));

            assertEquals("PC-FAST", pickCode);
            assertEquals(1, backend.requests().size());
            Recorded init = backend.requests().getFirst();
            assertEquals("Bearer " + bearer, init.headers().getFirst("Authorization"));
            assertEquals("name.bin", init.form("file_name"));
            assertEquals("5000", init.form("file_size"));
            assertEquals("U_1_123", init.form("target"));
            assertEquals(sha1(content), init.form("fileid"));
            assertNull(init.form("sign_key"));
            assertNull(init.form("sign_val"));
        }

        @Test
        @DisplayName("二次验证: 按 sign_check 的闭区间字节范围计算 SHA-1 回传 sign_key 与 sign_val 后重新初始化")
        void signChallenge_resendsWithRangeSha1() throws Exception {
            byte[] content = patterned(5000);
            List<Recorded> inits = new CopyOnWriteArrayList<>();
            backend.on("POST", INIT, request -> {
                inits.add(request);
                if (request.form("sign_key") == null) {
                    return Reply.ok(initResponse("{\"status\":7,\"code\":701,\"sign_key\":\"KEY-1\",\"sign_check\":\"100-299\","
                            + "\"callback\":[]}"));
                }
                return Reply.ok(initResponse("{\"status\":2,\"pick_code\":\"PC-SIGNED\",\"callback\":[]}"));
            });

            String pickCode = upload(file(content));

            assertEquals("PC-SIGNED", pickCode);
            assertEquals(2, inits.size());
            assertEquals("KEY-1", inits.get(1).form("sign_key"));
            assertEquals(sha1(Arrays.copyOfRange(content, 100, 300)), inits.get(1).form("sign_val"));
            assertEquals(inits.get(0).form("fileid"), inits.get(1).form("fileid"));
            assertEquals(sha1(content), inits.get(1).form("fileid"));
        }

        @Test
        @DisplayName("二次验证: 多轮挑战每轮都按最新的 sign_key 与范围重新计算")
        void signChallenge_repeatedRoundsUseLatestChallenge() throws Exception {
            byte[] content = patterned(3000);
            List<Recorded> inits = new CopyOnWriteArrayList<>();
            backend.on("POST", INIT, request -> {
                inits.add(request);
                return switch (inits.size()) {
                    case 1 -> Reply.ok(initResponse("{\"status\":7,\"code\":701,\"sign_key\":\"K1\",\"sign_check\":\"0-9\",\"callback\":[]}"));
                    case 2 -> Reply.ok(initResponse("{\"status\":7,\"code\":701,\"sign_key\":\"K2\",\"sign_check\":\"20-39\",\"callback\":[]}"));
                    default -> Reply.ok(initResponse("{\"status\":2,\"pick_code\":\"PC\",\"callback\":[]}"));
                };
            });

            upload(file(content));

            assertEquals(3, inits.size());
            assertEquals("K2", inits.get(2).form("sign_key"));
            assertEquals(sha1(Arrays.copyOfRange(content, 20, 40)), inits.get(2).form("sign_val"));
        }

        @Test
        @DisplayName("初始化接口返回 state=false 且 code 非零时以远端 message 抛出异常")
        void initError_throwsWithRemoteMessage() throws Exception {
            backend.on("POST", INIT, "{\"state\":false,\"code\":99,\"message\":\"token invalid\"}");
            File file = file(patterned(10));

            Exception e = assertThrows(Exception.class, () -> upload(file));

            assertTrue(e.getMessage().contains("token invalid"));
        }

        @Test
        @DisplayName("初始化返回未识别的状态值时抛出异常且不取上传凭证")
        void unknownStatus_throws() throws Exception {
            backend.on("POST", INIT, initResponse("{\"status\":3,\"pick_code\":\"x\",\"callback\":[]}"));
            File file = file(patterned(10));

            Exception e = assertThrows(Exception.class, () -> upload(file));

            assertTrue(e.getMessage().contains("3"));
            assertTrue(backend.requestsTo(GET_TOKEN).isEmpty());
        }

        @Test
        @DisplayName("初始化响应体不是 JSON 对象时抛出异常")
        void initNonJson_throws() throws Exception {
            backend.on("POST", INIT, "<html>bad gateway</html>");
            File file = file(patterned(10));

            assertThrows(RuntimeException.class, () -> upload(file));
        }

        @Test
        @DisplayName("上传凭证接口返回 state=false 时以远端 message 抛出异常，且不访问对象存储")
        void tokenError_throwsWithRemoteMessage() throws Exception {
            backend.on("POST", INIT, initResponse("{\"status\":1,\"pick_code\":\"PC\",\"bucket\":\"b\",\"object\":\"o\","
                    + "\"callback\":{\"callback\":\"c\",\"callback_var\":\"v\"}}"));
            backend.on("GET", GET_TOKEN, "{\"state\":false,\"code\":5,\"message\":\"quota exceeded\"}");
            File file = file(patterned(10));

            Exception e = assertThrows(Exception.class, () -> upload(file));

            assertTrue(messageChain(e).contains("quota exceeded"));
            assertEquals("Bearer " + bearer, backend.requestsTo(GET_TOKEN).getFirst().headers().getFirst("Authorization"));
        }

        private static String messageChain(Throwable throwable) {
            StringBuilder chain = new StringBuilder();
            for (Throwable t = throwable; t != null; t = t.getCause()) {
                chain.append(t.getMessage()).append('|');
            }
            return chain.toString();
        }

        @Test
        @DisplayName("普通上传: 用临时凭证把文件 PUT 到 bucket/object，回调头去掉 S3 元数据前缀，返回取件码")
        void normalUpload_putsFileWithOssCallbackHeaders() throws Exception {
            byte[] content = patterned(7000);
            List<CapturedPut> puts = new CopyOnWriteArrayList<>();
            try (ObjectStorageStub storage = new ObjectStorageStub(puts)) {
                backend.on("POST", INIT, initResponse("{\"status\":1,\"pick_code\":\"PC-NORMAL\",\"bucket\":\"my-bucket\","
                        + "\"endpoint\":\"" + storage.endpoint() + "\",\"object\":\"dir/obj.bin\",\"callback\":{\"callback\":\"{\\\"cb\\\":1}\",\"callback_var\":\"{\\\"var\\\":2}\"}}"));
                backend.on("GET", GET_TOKEN, request -> Reply.ok(tokenReply("https://credential.example").body()
                        .replace("\"Expiration\"", "\"transfer_config\":{\"rate\":1048576,\"unit\":\"bytes_per_second\"},\"Expiration\"")));

                backend.on("GET", "https://proapi.115.com/open/user/info", "{\"state\":true,\"data\":{\"user_id\":123}}");

                String pickCode = upload(file(content));

                assertEquals("PC-NORMAL", pickCode);
            }

            assertEquals(1, puts.size());
            CapturedPut put = puts.getFirst();
            assertEquals("PUT", put.method());
            assertEquals("/dir/obj.bin", put.path());
            assertEquals("8388608", put.headers().get("x-oss-traffic-limit"));
            assertArrayEquals(content, put.body());
            assertEquals(Base64.getEncoder().encodeToString("{\"cb\":1}".getBytes(StandardCharsets.UTF_8)),
                    put.headers().get("x-oss-callback"));
            assertEquals(Base64.getEncoder().encodeToString("{\"var\":2}".getBytes(StandardCharsets.UTF_8)),
                    put.headers().get("x-oss-callback-var"));
            assertNull(put.headers().get("x-amz-meta-x-oss-callback"));
            assertNull(put.headers().get("x-amz-meta-x-oss-callback-var"));
            assertEquals("STS-TOKEN", put.headers().get("x-amz-security-token"));
            assertTrue(put.headers().get("authorization").contains("Credential=AKID/"));
        }

        @ParameterizedTest
        @CsvSource(value = {
                "-, oss-cn-shenzhen.aliyuncs.com, obj123, fhnfile.oss-cn-shenzhen.aliyuncs.com, /obj123",
                "-, oss-cn-shenzhen.aliyuncs.com, fhnfile/sub/obj, fhnfile.oss-cn-shenzhen.aliyuncs.com, /fhnfile/sub/obj",
                "up-file.115.com, oss-cn-shenzhen.aliyuncs.com, obj123, up-file.115.com, /obj123",
                "-, up-file.115.com, obj123, up-file.115.com, /obj123",
                "-, fhnfile.oss-cn-shenzhen.aliyuncs.com, obj123, fhnfile.oss-cn-shenzhen.aliyuncs.com, /obj123"
        }, nullValues = "-")
        @DisplayName("普通上传按 OSS 区域域名或已绑定的桶域名生成最终 PUT 地址")
        void addressesOssPutObject(String taskHost, String credentialHost, String object, String expectedHost, String expectedPath)
                throws Exception {
            SdkHttpClient transport = mock(SdkHttpClient.class);
            ExecutableHttpRequest exchange = mock(ExecutableHttpRequest.class);
            when(transport.prepareRequest(any())).thenReturn(exchange);
            when(exchange.call()).thenReturn(HttpExecuteResponse.builder()
                    .response(SdkHttpResponse.builder().statusCode(200).build()).build());
            uploads = new Open115UploadUtils(api, endpoint -> S3Client.builder().endpointOverride(endpoint).httpClient(transport));
            String taskEndpoint = taskHost == null ? "" : "\"endpoint\":\"https://" + taskHost + "\",";
            backend.on("POST", INIT, initResponse("{" + taskEndpoint + "\"status\":1,\"bucket\":\"fhnfile\","
                    + "\"object\":\"" + object + "\",\"callback\":{\"callback\":\"c\",\"callback_var\":\"v\"}}"));
            backend.on("GET", GET_TOKEN, request -> tokenReply("https://" + credentialHost));

            upload(file(patterned(12)));

            ArgumentCaptor<HttpExecuteRequest> capture = ArgumentCaptor.forClass(HttpExecuteRequest.class);
            verify(transport).prepareRequest(capture.capture());
            SdkHttpRequest request = capture.getValue().httpRequest();
            assertEquals(SdkHttpMethod.PUT, request.method());
            assertEquals(expectedHost, request.host());
            assertEquals(expectedPath, request.encodedPath());
        }

        @Test
        @DisplayName("上传凭证按访问令牌缓存: 同一令牌的第二次上传复用凭证，不同令牌重新获取")
        void uploadToken_cachedPerAccessToken() throws Exception {
            List<CapturedPut> puts = new CopyOnWriteArrayList<>();
            try (ObjectStorageStub storage = new ObjectStorageStub(puts)) {
                backend.on("POST", INIT, initResponse("{\"status\":1,\"pick_code\":\"PC\",\"bucket\":\"b\",\"object\":\"o\","
                        + "\"callback\":{\"callback\":\"c\",\"callback_var\":\"v\"}}"));
                backend.on("GET", GET_TOKEN, request -> tokenReply(storage.endpoint()));

                upload(file(patterned(10)));
                upload(file(patterned(11)));
                assertEquals(1, tokenCalls.get());

                bearer = "at-other-" + UUID.randomUUID();
                upload(file(patterned(12)));
                assertEquals(2, tokenCalls.get());
            }

            assertEquals(3, puts.size());
        }

        @Test
        @DisplayName("即将到期的凭证在下一次普通上传前重新获取")
        void refreshesCredentialsNearExpiration() throws Exception {
            try (ObjectStorageStub storage = new ObjectStorageStub(new ArrayList<>())) {
                backend.on("POST", INIT, initResponse("{\"status\":1,\"bucket\":\"b\",\"object\":\"o\","
                        + "\"callback\":{\"callback\":\"c\",\"callback_var\":\"v\"}}"));
                backend.on("GET", GET_TOKEN, request -> Reply.ok(tokenReply(storage.endpoint()).body()
                        .replaceFirst("\"Expiration\":\"[^\"]+\"", "\"Expiration\":\"" + Instant.now().plusSeconds(5) + "\"")));
                upload(file(patterned(1)));
                upload(file(patterned(2)));
                assertEquals(2, tokenCalls.get());
            }
        }

        @Test
        @DisplayName("对象存储拒绝上传时异常向上传播，不返回取件码")
        void storageRejects_propagates() throws Exception {
            try (ObjectStorageStub storage = new ObjectStorageStub(new ArrayList<>(), 403)) {
                backend.on("POST", INIT, initResponse("{\"status\":1,\"pick_code\":\"PC\",\"bucket\":\"b\",\"object\":\"o\","
                        + "\"callback\":{\"callback\":\"c\",\"callback_var\":\"v\"}}"));
                backend.on("GET", GET_TOKEN, request -> tokenReply(storage.endpoint()));
                File file = file(patterned(10));

                assertThrows(Exception.class, () -> upload(file));
            }
        }

        @Test
        @DisplayName("二次验证持续失败时在有限次数内终止")
        void signChallenge_boundedRetries() throws Exception {
            AtomicInteger inits = new AtomicInteger();
            backend.on("POST", INIT, request -> {
                if (inits.incrementAndGet() > 20) {
                    return Reply.ok(initResponse("{\"status\":3,\"callback\":[]}"));
                }
                return Reply.ok(initResponse("{\"status\":7,\"code\":701,\"sign_key\":\"K\",\"sign_check\":\"0-4\",\"callback\":[]}"));
            });
            File file = file(patterned(100));

            Exception e = assertThrows(SystemException.class, () -> upload(file));

            assertEquals(5, inits.get());
            assertTrue(e.getMessage().contains("二次验证"));
        }

        @Test
        @DisplayName("并发上传各自计算正确的文件 SHA-1")
        void concurrentUploads_computeIndependentSha1() throws Exception {
            Map<String, String> fileIdBySize = new ConcurrentHashMap<>();
            backend.on("POST", INIT, request -> {
                fileIdBySize.put(request.form("file_size"), request.form("fileid"));
                return Reply.ok(initResponse("{\"status\":2,\"pick_code\":\"PC\",\"callback\":[]}"));
            });
            Map<Integer, byte[]> contents = new ConcurrentHashMap<>();
            List<File> files = new ArrayList<>();
            for (int i = 0; i < 16; i++) {
                byte[] content = patterned(200_000 + i);
                contents.put(content.length, content);
                files.add(file(content));
            }
            ExecutorService pool = Executors.newFixedThreadPool(8);
            try {
                List<Future<String>> futures = new ArrayList<>();
                for (File f : files) {
                    futures.add(pool.submit(() -> upload(f)));
                }
                for (Future<String> future : futures) {
                    future.get();
                }
            } finally {
                pool.shutdownNow();
            }

            for (Map.Entry<Integer, byte[]> entry : contents.entrySet()) {
                assertEquals(sha1(entry.getValue()), fileIdBySize.get(String.valueOf(entry.getKey())));
            }
        }

        private record CapturedPut(String method, String path, Map<String, String> headers, byte[] body) {

        }

        /**
         * 本机回环上的最小 S3 兼容端点，只记录收到的 PUT 并返回固定状态码。
         */
        private static final class ObjectStorageStub implements AutoCloseable {

            private final HttpServer server;

            ObjectStorageStub(List<CapturedPut> sink) throws Exception {
                this(sink, 200);
            }

            ObjectStorageStub(List<CapturedPut> sink, int status) throws Exception {
                server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
                server.createContext("/", exchange -> {
                    ByteArrayOutputStream body = new ByteArrayOutputStream();
                    exchange.getRequestBody().transferTo(body);
                    Map<String, String> headers = new ConcurrentHashMap<>();
                    exchange.getRequestHeaders().forEach((name, values) -> headers.put(name.toLowerCase(), values.getFirst()));
                    sink.add(new CapturedPut(exchange.getRequestMethod(), exchange.getRequestURI().getPath(), headers,
                            body.toByteArray()));
                    exchange.sendResponseHeaders(status, -1);
                    exchange.close();
                });
                server.start();
            }

            String endpoint() {
                return "https://up-file.test:" + server.getAddress().getPort();
            }

            @Override
            public void close() {
                server.stop(0);
            }

        }

    }

}