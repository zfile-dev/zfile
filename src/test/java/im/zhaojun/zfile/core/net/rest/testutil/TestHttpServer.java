package im.zhaojun.zfile.core.net.rest.testutil;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.function.Function;

/**
 * 测试用 HTTP 服务器。
 *
 * <p>基于 JDK 自带的 {@link HttpServer} 实现，无需额外依赖。
 * 支持自定义响应、延迟响应、重定向等测试场景。</p>
 *
 * <p>使用示例：</p>
 * <pre>{@code
 * try (TestHttpServer server = new TestHttpServer()) {
 *     server.enqueue("/test", "Hello");
 *     server.start();
 *
 *     String response = restClient.get()
 *         .uri(server.url("/test"))
 *         .retrieve()
 *         .body(String.class);
 *     assertThat(response).isEqualTo("Hello");
 * }
 * }</pre>
 */
public class TestHttpServer implements AutoCloseable {

    private final HttpServer server;

    private final int port;

    private final Map<String, HttpHandler> handlers = new HashMap<>();

    /**
     * 创建测试服务器（使用随机可用端口）。
     */
    public TestHttpServer() throws IOException {
        this(0);
    }

    /**
     * 创建测试服务器。
     *
     * @param port 端口号，0 表示使用随机可用端口
     */
    public TestHttpServer(int port) throws IOException {
        this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        this.server.setExecutor(Executors.newFixedThreadPool(10));
        this.port = this.server.getAddress().getPort();
    }

    /**
     * 启动服务器。
     */
    public void start() {
        server.start();
    }

    /**
     * 获取服务器端口。
     */
    public int getPort() {
        return port;
    }

    /**
     * 获取完整的 URL。
     *
     * @param path 路径
     * @return 完整 URL
     */
    public String url(String path) {
        String p = path.startsWith("/") ? path : "/" + path;
        return "http://127.0.0.1:" + port + p;
    }

    /**
     * 注册固定响应。
     *
     * @param path     路径
     * @param response 响应内容
     */
    public void enqueue(String path, String response) {
        enqueue(path, 200, response, "text/plain");
    }

    /**
     * 注册固定响应（指定状态码和内容类型）。
     *
     * @param path        路径
     * @param statusCode  HTTP 状态码
     * @param response    响应内容
     * @param contentType 内容类型
     */
    public void enqueue(String path, int statusCode, String response, String contentType) {
        HttpHandler handler = exchange -> {
            sendResponse(exchange, statusCode, response, contentType);
        };
        registerHandler(path, handler);
    }

    /**
     * 注册不自动追加 charset 的响应，用于测试客户端对响应字符集的处理。
     *
     * @param path        路径
     * @param response    响应内容(按 UTF-8 写出字节)
     * @param contentType 原样写入的 Content-Type(不追加 charset)
     */
    public void enqueueWithoutCharset(String path, String response, String contentType) {
        HttpHandler handler = exchange -> {
            byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", contentType);
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        };
        registerHandler(path, handler);
    }

    /**
     * 注册 JSON 响应。
     *
     * @param path     路径
     * @param jsonBody JSON 内容
     */
    public void enqueueJson(String path, String jsonBody) {
        enqueue(path, 200, jsonBody, "application/json");
    }

    /**
     * 注册延迟响应。
     *
     * @param path      路径
     * @param delayMs   延迟时间（毫秒）
     * @param response  响应内容
     */
    public void enqueueDelayed(String path, long delayMs, String response) {
        HttpHandler handler = exchange -> {
            try {
                Thread.sleep(delayMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            sendResponse(exchange, 200, response, "text/plain");
        };
        registerHandler(path, handler);
    }

    /**
     * 注册重定向响应。
     *
     * @param path       原路径
     * @param statusCode 重定向状态码（301/302/303/307/308）
     * @param location   重定向目标
     */
    public void enqueueRedirect(String path, int statusCode, String location) {
        HttpHandler handler = exchange -> {
            exchange.getResponseHeaders().set("Location", location);
            exchange.sendResponseHeaders(statusCode, -1);
            exchange.close();
        };
        registerHandler(path, handler);
    }

    /**
     * 注册自定义处理器。
     *
     * @param path    路径
     * @param handler 请求处理函数，接收 HttpExchange 返回响应内容
     */
    public void enqueueHandler(String path, Function<HttpExchange, String> handler) {
        HttpHandler httpHandler = exchange -> {
            String response = handler.apply(exchange);
            sendResponse(exchange, 200, response, "text/plain");
        };
        registerHandler(path, httpHandler);
    }

    /**
     * 注册计数处理器，返回当前请求次数。
     *
     * @param path 路径
     * @return 请求计数器
     */
    public RequestCounter enqueueCounter(String path) {
        RequestCounter counter = new RequestCounter();
        HttpHandler handler = exchange -> {
            int count = counter.increment();
            sendResponse(exchange, 200, String.valueOf(count), "text/plain");
        };
        registerHandler(path, handler);
        return counter;
    }

    /**
     * 注册只声明 Content-Length 而不发送正文的端点，用于测试客户端按声明长度拒绝读取。
     *
     * @param path          路径
     * @param contentLength 响应头声明的 Content-Length
     * @return 请求计数器
     */
    public RequestCounter enqueueDeclaredLength(String path, long contentLength) {
        RequestCounter counter = new RequestCounter();
        HttpHandler handler = exchange -> {
            counter.increment();
            exchange.sendResponseHeaders(200, contentLength);
            // 响应头写入缓冲区，不 flush 时提前关闭会导致客户端读不到响应头。
            exchange.getResponseBody().flush();
            exchange.close();
        };
        registerHandler(path, handler);
        return counter;
    }

    /**
     * 注册不声明 Content-Length 的分块响应，用于测试客户端在读取过程中按实际长度中止。
     *
     * @param path     路径
     * @param response 响应内容(按 UTF-8 写出字节)
     */
    public void enqueueChunked(String path, String response) {
        HttpHandler handler = exchange -> {
            exchange.sendResponseHeaders(200, 0);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(response.getBytes(StandardCharsets.UTF_8));
            } catch (IOException ignored) {
                // 客户端读到上限后会提前断开连接，剩余正文写入失败属于预期。
            }
        };
        registerHandler(path, handler);
    }

    /**
     * 注册带时间戳的响应，用于测试限流。
     *
     * @param path 路径
     * @return 时间记录器
     */
    public TimestampRecorder enqueueTimestamped(String path) {
        TimestampRecorder recorder = new TimestampRecorder();
        HttpHandler handler = exchange -> {
            long timestamp = System.nanoTime();
            recorder.record(timestamp);
            sendResponse(exchange, 200, String.valueOf(timestamp), "text/plain");
        };
        registerHandler(path, handler);
        return recorder;
    }

    /**
     * 注册需要读取超时的端点（服务端不返回数据）。
     *
     * @param path      路径
     * @param delayMs   延迟时间（毫秒）
     */
    public void enqueueReadTimeout(String path, long delayMs) {
        HttpHandler handler = exchange -> {
            try {
                // 发送响应头，但延迟发送响应体
                exchange.sendResponseHeaders(200, 0);
                Thread.sleep(delayMs);
                OutputStream os = exchange.getResponseBody();
                os.write("delayed".getBytes(StandardCharsets.UTF_8));
                os.close();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
        registerHandler(path, handler);
    }

    /**
     * 注册连接后立即关闭的端点（模拟连接重置）。
     *
     * @param path 路径
     */
    public void enqueueConnectionReset(String path) {
        HttpHandler handler = exchange -> {
            // 直接关闭连接，不发送响应
            exchange.close();
        };
        registerHandler(path, handler);
    }

    private void registerHandler(String path, HttpHandler handler) {
        String p = path.startsWith("/") ? path : "/" + path;
        handlers.put(p, handler);
        server.createContext(p, handler);
    }

    private void sendResponse(HttpExchange exchange, int statusCode, String response, String contentType) throws IOException {
        byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType + "; charset=utf-8");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }

    /**
     * 请求计数器。
     */
    public static class RequestCounter {

        private int count = 0;

        public synchronized int increment() {
            return ++count;
        }

        public synchronized int getCount() {
            return count;
        }

    }

    /**
     * 时间戳记录器，用于测试限流。
     */
    public static class TimestampRecorder {

        private final java.util.List<Long> timestamps = new java.util.ArrayList<>();

        public synchronized void record(long timestamp) {
            timestamps.add(timestamp);
        }

        /**
         * 获取时间戳列表（返回内部可变列表）。
         *
         * <p>该方法主要用于测试场景（例如预热请求后需要清空记录），因此直接返回内部列表，便于调用方执行
         * {@code clear()} 等操作。</p>
         *
         * <p>注意：该列表为内部数据结构，请勿在并发场景下在未完成请求的同时对其进行修改。</p>
         *
         * @return 时间戳列表（内部可变列表）
         */
        public synchronized java.util.List<Long> getTimestamps() {
            return timestamps;
        }

        /**
         * 计算请求间隔（纳秒）。
         */
        public synchronized java.util.List<Long> getIntervals() {
            java.util.List<Long> intervals = new java.util.ArrayList<>();
            for (int i = 1; i < timestamps.size(); i++) {
                intervals.add(timestamps.get(i) - timestamps.get(i - 1));
            }
            return intervals;
        }

        /**
         * 计算平均间隔（毫秒）。
         */
        public synchronized double getAverageIntervalMs() {
            java.util.List<Long> intervals = getIntervals();
            if (intervals.isEmpty()) {
                return 0;
            }
            long sum = 0;
            for (Long interval : intervals) {
                sum += interval;
            }
            return sum / (double) intervals.size() / 1_000_000.0;
        }

        public synchronized int size() {
            return timestamps.size();
        }

    }

}