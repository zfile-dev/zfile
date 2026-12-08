package im.zhaojun.zfile.module.storage.testutil;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 在本机端口提供单个文件的 HTTP 服务，按 {@link Mode} 决定如何响应 Range 请求，并记录请求头和实际写出的字节数。
 */
public class RangeHttpFixture implements AutoCloseable {

    /**
     * 服务端对 Range 请求的处理方式。
     */
    public enum Mode {

        /**
         * 按请求区间返回 206.
         */
        HONOR_RANGE,

        /**
         * 忽略 Range，以 200 返回完整内容.
         */
        IGNORE_RANGE,

        /**
         * 返回 206，但内容和 Content-Range 都从请求位置的下一个字节开始.
         */
        SHIFTED_RANGE,

        /**
         * 以 503 拒绝请求.
         */
        UNAVAILABLE

    }

    private static final Pattern RANGE = Pattern.compile("bytes=(\\d+)-(\\d+)");

    private static final int WRITE_CHUNK = 64 * 1024;

    private final HttpServer server;

    private final byte[] content;

    private volatile Mode mode = Mode.HONOR_RANGE;

    private final List<Headers> requestHeaders = new CopyOnWriteArrayList<>();

    private final AtomicLong bytesWritten = new AtomicLong();

    private volatile CountDownLatch responseFinished = new CountDownLatch(1);

    public RangeHttpFixture(String path, byte[] content) throws IOException {
        this.content = content;
        this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        this.server.setExecutor(Executors.newFixedThreadPool(4));
        this.server.createContext(path, this::handle);
        this.server.start();
    }

    public String url(String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }

    public void setMode(Mode mode) {
        this.mode = mode;
    }

    public List<Headers> requestHeaders() {
        return List.copyOf(requestHeaders);
    }

    /**
     * 等待最近一次响应写完或因客户端断开而结束，返回服务端写出的响应体字节数。
     */
    public long awaitBytesWritten() throws InterruptedException {
        if (!responseFinished.await(10, TimeUnit.SECONDS)) {
            throw new AssertionError("响应在 10 秒内没有结束");
        }
        return bytesWritten.get();
    }

    private void handle(HttpExchange exchange) throws IOException {
        requestHeaders.add(exchange.getRequestHeaders());
        bytesWritten.set(0);
        responseFinished = new CountDownLatch(1);
        try {
            if (mode == Mode.UNAVAILABLE) {
                exchange.sendResponseHeaders(503, -1);
                return;
            }
            Matcher matcher = RANGE.matcher(String.valueOf(exchange.getRequestHeaders().getFirst("Range")));
            if (mode == Mode.IGNORE_RANGE || !matcher.matches()) {
                exchange.sendResponseHeaders(200, content.length);
                write(exchange, 0, content.length);
                return;
            }
            long start = Long.parseLong(matcher.group(1)) + (mode == Mode.SHIFTED_RANGE ? 1 : 0);
            if (start >= content.length) {
                exchange.getResponseHeaders().set("Content-Range", "bytes */" + content.length);
                exchange.sendResponseHeaders(416, -1);
                return;
            }
            long end = Math.min(Long.parseLong(matcher.group(2)), content.length - 1);
            exchange.getResponseHeaders().set("Content-Range", "bytes " + start + "-" + end + "/" + content.length);
            exchange.sendResponseHeaders(206, end - start + 1);
            write(exchange, (int) start, (int) (end - start + 1));
        } finally {
            exchange.close();
            responseFinished.countDown();
        }
    }

    private void write(HttpExchange exchange, int offset, int length) {
        try (OutputStream outputStream = exchange.getResponseBody()) {
            for (int written = 0; written < length; written += WRITE_CHUNK) {
                int size = Math.min(WRITE_CHUNK, length - written);
                outputStream.write(content, offset + written, size);
                outputStream.flush();
                bytesWritten.addAndGet(size);
            }
        } catch (IOException e) {
            // 客户端提前断开连接，已写出的字节数保留在 bytesWritten 中
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }

}