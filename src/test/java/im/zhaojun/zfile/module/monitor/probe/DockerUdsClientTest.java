package im.zhaojun.zfile.module.monitor.probe;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("DockerUdsClient")
class DockerUdsClientTest {

    @Nested
    @DisplayName("HTTP 响应解析")
    class Parse {

        @Test
        @DisplayName("200 OK 响应正确切分 status / body")
        void parse_okResponse() throws Exception {
            String raw = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n\r\n{\"Id\":\"abc\"}";
            DockerUdsClient.HttpResponse resp = DockerUdsClient.parse(raw.getBytes(StandardCharsets.UTF_8));
            assertEquals(200, resp.status());
            assertEquals("OK", resp.reason());
            assertEquals("{\"Id\":\"abc\"}", resp.body());
        }

        @Test
        @DisplayName("404 响应能正确读取状态码与 body")
        void parse_notFoundResponse() throws Exception {
            String raw = "HTTP/1.1 404 Not Found\r\n\r\n{\"message\":\"no such container\"}";
            DockerUdsClient.HttpResponse resp = DockerUdsClient.parse(raw.getBytes(StandardCharsets.UTF_8));
            assertEquals(404, resp.status());
            assertEquals("Not Found", resp.reason());
            assertEquals("{\"message\":\"no such container\"}", resp.body());
        }

        @Test
        @DisplayName("空响应抛 IOException")
        void parse_emptyResponse_throws() {
            assertThrows(IOException.class,
                    () -> DockerUdsClient.parse(new byte[0]),
                    "空响应应抛 IOException");
        }

        @Test
        @DisplayName("无 header 终止符抛 IOException")
        void parse_noHeaderEnd_throws() {
            String raw = "HTTP/1.1 200 OK\r\nContent-Type: application/json";
            assertThrows(IOException.class,
                    () -> DockerUdsClient.parse(raw.getBytes(StandardCharsets.UTF_8)),
                    "缺少 \\r\\n\\r\\n 应抛 IOException");
        }

        @Test
        @DisplayName("状态码非数字抛 IOException")
        void parse_badStatusCode_throws() {
            String raw = "HTTP/1.1 X OK\r\n\r\n";
            assertThrows(IOException.class,
                    () -> DockerUdsClient.parse(raw.getBytes(StandardCharsets.UTF_8)));
        }

        @Test
        @DisplayName("UTF-8 body 正确解码")
        void parse_utf8Body() throws Exception {
            String body = "{\"name\":\"测试\"}";
            String raw = "HTTP/1.1 200 OK\r\n\r\n" + body;
            DockerUdsClient.HttpResponse resp = DockerUdsClient.parse(raw.getBytes(StandardCharsets.UTF_8));
            assertEquals(body, resp.body());
        }

        @Test
        @DisplayName("Transfer-Encoding: chunked 单 chunk 正确解码")
        void parse_chunkedSingleChunk() throws Exception {
            String json = "{\"Id\":\"abc123\"}";
            String hex = Integer.toHexString(json.getBytes(StandardCharsets.UTF_8).length);
            String raw = "HTTP/1.1 200 OK\r\n"
                    + "Content-Type: application/json\r\n"
                    + "Transfer-Encoding: chunked\r\n"
                    + "\r\n"
                    + hex + "\r\n" + json + "\r\n"
                    + "0\r\n\r\n";
            DockerUdsClient.HttpResponse resp = DockerUdsClient.parse(raw.getBytes(StandardCharsets.UTF_8));
            assertEquals(200, resp.status());
            assertEquals(json, resp.body());
        }

        @Test
        @DisplayName("Transfer-Encoding: chunked 多 chunk 顺序拼接")
        void parse_chunkedMultipleChunks() throws Exception {
            String part1 = "{\"Id\":\"abc\",";
            String part2 = "\"Name\":\"/zfile\"}";
            String hex1 = Integer.toHexString(part1.getBytes(StandardCharsets.UTF_8).length);
            String hex2 = Integer.toHexString(part2.getBytes(StandardCharsets.UTF_8).length);
            String raw = "HTTP/1.1 200 OK\r\n"
                    + "Transfer-Encoding: chunked\r\n"
                    + "\r\n"
                    + hex1 + "\r\n" + part1 + "\r\n"
                    + hex2 + "\r\n" + part2 + "\r\n"
                    + "0\r\n\r\n";
            DockerUdsClient.HttpResponse resp = DockerUdsClient.parse(raw.getBytes(StandardCharsets.UTF_8));
            assertEquals(part1 + part2, resp.body());
        }

        @Test
        @DisplayName("chunk-extension 段被正确忽略")
        void parse_chunkedWithExtension() throws Exception {
            String json = "{\"ok\":true}";
            String hex = Integer.toHexString(json.getBytes(StandardCharsets.UTF_8).length);
            String raw = "HTTP/1.1 200 OK\r\n"
                    + "Transfer-Encoding: chunked\r\n"
                    + "\r\n"
                    + hex + ";name=value\r\n" + json + "\r\n"
                    + "0\r\n\r\n";
            DockerUdsClient.HttpResponse resp = DockerUdsClient.parse(raw.getBytes(StandardCharsets.UTF_8));
            assertEquals(json, resp.body());
        }

        @Test
        @DisplayName("Transfer-Encoding 头大小写不敏感")
        void parse_chunkedHeaderCaseInsensitive() throws Exception {
            String json = "{\"x\":1}";
            String hex = Integer.toHexString(json.getBytes(StandardCharsets.UTF_8).length);
            String raw = "HTTP/1.1 200 OK\r\n"
                    + "TRANSFER-ENCODING: Chunked\r\n"
                    + "\r\n"
                    + hex + "\r\n" + json + "\r\n"
                    + "0\r\n\r\n";
            DockerUdsClient.HttpResponse resp = DockerUdsClient.parse(raw.getBytes(StandardCharsets.UTF_8));
            assertEquals(json, resp.body());
        }

        @Test
        @DisplayName("chunked 数据长度不足抛 IOException")
        void parse_chunkedTruncated_throws() {
            // 声明 100 字节但只给 5 字节
            String raw = "HTTP/1.1 200 OK\r\n"
                    + "Transfer-Encoding: chunked\r\n"
                    + "\r\n"
                    + "64\r\nshort";
            assertThrows(IOException.class,
                    () -> DockerUdsClient.parse(raw.getBytes(StandardCharsets.UTF_8)),
                    "chunk 长度不足应抛 IOException");
        }

        @Test
        @DisplayName("chunked size 非 hex 抛 IOException")
        void parse_chunkedBadSize_throws() {
            String raw = "HTTP/1.1 200 OK\r\n"
                    + "Transfer-Encoding: chunked\r\n"
                    + "\r\n"
                    + "ZZZ\r\nbody\r\n0\r\n\r\n";
            assertThrows(IOException.class,
                    () -> DockerUdsClient.parse(raw.getBytes(StandardCharsets.UTF_8)));
        }

        @Test
        @DisplayName("Docker inspect 的 chunked 响应可正确解析")
        void parse_dockerInspectChunked_regression() throws Exception {
            // chunk size '7fa' 的第二位 'f' (code 102) 属于块长度，不能作为 JSON 内容交给 Jackson。
            String json = "{\"Id\":\"fdb0b5383384\",\"State\":{\"Running\":true}}";
            String hex = Integer.toHexString(json.getBytes(StandardCharsets.UTF_8).length);
            String raw = "HTTP/1.1 200 OK\r\n"
                    + "Api-Version: 1.43\r\n"
                    + "Content-Type: application/json\r\n"
                    + "Transfer-Encoding: chunked\r\n"
                    + "\r\n"
                    + hex + "\r\n" + json + "\r\n"
                    + "0\r\n\r\n";
            DockerUdsClient.HttpResponse resp = DockerUdsClient.parse(raw.getBytes(StandardCharsets.UTF_8));
            assertEquals(json, resp.body());
        }

    }

    @Nested
    @DisplayName("UDS 错误处理")
    class UdsErrors {

        @Test
        @DisplayName("socket 路径不存在抛 IOException")
        void get_socketMissing_throws() {
            DockerUdsClient client = new DockerUdsClient(
                    Path.of("/tmp/non-existent-docker-sock-" + System.nanoTime()),
                    Duration.ofMillis(500));
            IOException ex = assertThrows(IOException.class, () -> client.get("/containers/abc/json"));
            assertNotNull(ex.getMessage());
        }

    }

    @Nested
    @DisplayName("UDS 请求")
    class UdsRequest {

        @TempDir
        Path tempDir;

        private Path socketPath;

        private ServerSocketChannel server;

        private ExecutorService serverExecutor;

        @BeforeEach
        void startServer() throws IOException {
            socketPath = tempDir.resolve("d.sock");
            server = ServerSocketChannel.open(StandardProtocolFamily.UNIX);
            server.bind(UnixDomainSocketAddress.of(socketPath));
            serverExecutor = Executors.newSingleThreadExecutor();
        }

        @AfterEach
        void stopServer() throws IOException {
            serverExecutor.shutdownNow();
            server.close();
        }

        @Test
        @DisplayName("服务端返回完整 HTTP 响应时发送 Connection: close 请求并解析状态码和正文")
        void get_validResponse_parsesResponse() throws Exception {
            String body = "{\"Id\":\"abc\"}";
            Future<String> receivedRequest = serverExecutor.submit(() -> {
                try (SocketChannel peer = server.accept()) {
                    String request = readRequestHead(peer);
                    String response = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n\r\n" + body;
                    peer.write(ByteBuffer.wrap(response.getBytes(StandardCharsets.UTF_8)));
                    return request;
                }
            });
            DockerUdsClient client = new DockerUdsClient(socketPath, Duration.ofSeconds(10));

            DockerUdsClient.HttpResponse response = client.get("/containers/abc/json");

            assertEquals(200, response.status());
            assertEquals("OK", response.reason());
            assertEquals(body, response.body());
            String request = receivedRequest.get(10, TimeUnit.SECONDS);
            assertTrue(request.startsWith("GET /containers/abc/json HTTP/1.1\r\n"), request);
            assertTrue(request.contains("\r\nConnection: close\r\n"), request);
        }

        @Test
        @DisplayName("服务端接受连接但不响应时到达总时限后抛出超时异常并关闭连接")
        void get_serverNeverResponds_timesOutAndClosesConnection() throws Exception {
            CountDownLatch clientClosed = serveWithoutResponse();
            Duration timeout = Duration.ofMillis(300);
            DockerUdsClient client = new DockerUdsClient(socketPath, timeout);

            long start = System.nanoTime();
            IOException ex = assertTimeoutPreemptively(Duration.ofSeconds(10),
                    () -> assertThrows(IOException.class, () -> client.get("/containers/abc/json")));
            long elapsedNanos = System.nanoTime() - start;

            assertInstanceOf(TimeoutException.class, ex.getCause());
            assertTrue(elapsedNanos >= timeout.toNanos(), "超时前不应放弃等待，实际等待 " + elapsedNanos + " ns");
            assertTrue(clientClosed.await(10, TimeUnit.SECONDS), "超时后应关闭连接");
        }

        @Test
        @DisplayName("等待响应时线程已被中断则抛出 InterruptedIOException、保留中断标记并关闭连接")
        void get_interrupted_throwsInterruptedIoException() throws Exception {
            CountDownLatch clientClosed = serveWithoutResponse();
            DockerUdsClient client = new DockerUdsClient(socketPath, Duration.ofSeconds(10));

            Thread.currentThread().interrupt();
            try {
                assertThrows(InterruptedIOException.class, () -> client.get("/containers/abc/json"));
                assertTrue(Thread.currentThread().isInterrupted());
            } finally {
                Thread.interrupted();
            }
            assertTrue(clientClosed.await(10, TimeUnit.SECONDS), "中断后应关闭连接");
        }

        /**
         * 接受一个连接并读取请求但不返回响应，客户端关闭连接后计数归零。
         */
        private CountDownLatch serveWithoutResponse() {
            CountDownLatch clientClosed = new CountDownLatch(1);
            serverExecutor.submit(() -> {
                try (SocketChannel peer = server.accept()) {
                    ByteBuffer buf = ByteBuffer.allocate(4096);
                    while (peer.read(buf) >= 0) {
                        buf.clear();
                    }
                    clientClosed.countDown();
                }
                return null;
            });
            return clientClosed;
        }

        private String readRequestHead(SocketChannel peer) throws IOException {
            ByteBuffer buf = ByteBuffer.allocate(4096);
            StringBuilder request = new StringBuilder();
            while (!request.toString().contains("\r\n\r\n")) {
                buf.clear();
                if (peer.read(buf) < 0) {
                    break;
                }
                request.append(new String(buf.array(), 0, buf.position(), StandardCharsets.ISO_8859_1));
            }
            return request.toString();
        }

    }

}