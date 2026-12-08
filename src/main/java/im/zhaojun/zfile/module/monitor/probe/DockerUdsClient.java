package im.zhaojun.zfile.module.monitor.probe;

import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 通过 Unix Domain Socket 发送 Docker HTTP GET 请求；支持分块响应，请求使用 Connection: close。
 *
 * @author zhaojun
 */
@Slf4j
public final class DockerUdsClient {

    /**
     * 响应体最大长度上限（1 MiB），防止异常响应耗尽内存.
     */
    public static final int MAX_RESPONSE_BYTES = 1024 * 1024;

    /**
     * HTTP 响应解析结果.
     *
     * @param   status
     *          状态码
     * @param   reason
     *          状态原因短语
     * @param   body
     *          响应体（UTF-8 解码），可能被截断
     */
    public record HttpResponse(int status, String reason, String body) {}

    private final Path socketPath;

    private final Duration timeout;

    /**
     * @param   socketPath
     *          UDS 路径，如 /var/run/docker.sock 或 /run/podman/podman.sock
     * @param   timeout
     *          单次请求从连接到读完响应的总时限
     */
    public DockerUdsClient(Path socketPath, Duration timeout) {
        this.socketPath = socketPath;
        this.timeout = timeout;
    }

    /**
     * 通过 Unix socket 执行 HTTP GET，返回解析后的响应。
     * 连接、发送请求和读取响应共用构造时传入的总时限，到期时关闭连接。
     *
     * @param   requestPath
     *          请求路径，例如 /containers/abc/json
     * @return  解析后的 HTTP 响应
     * @throws IOException
     *          IO 异常；超过总时限时原因为 {@link TimeoutException}；等待期间线程被中断时为
     *          {@link InterruptedIOException}，中断标记保留
     */
    public HttpResponse get(String requestPath) throws IOException {
        // 提前校验 socket 文件可读：其权限通常为 0660，当前用户无读权限时直接抛出异常，避免连接时才失败
        if (!Files.exists(socketPath)) {
            throw new IOException("docker.sock 不存在: " + socketPath);
        }
        if (!Files.isReadable(socketPath)) {
            throw new IOException("docker.sock 不可读，请确认权限: " + socketPath);
        }

        long deadlineNanos = System.nanoTime() + timeout.toNanos();
        UnixDomainSocketAddress addr = UnixDomainSocketAddress.of(socketPath);
        try (SocketChannel ch = SocketChannel.open(StandardProtocolFamily.UNIX);
             Selector selector = Selector.open()) {
            ch.configureBlocking(false);
            SelectionKey key = ch.register(selector, 0);
            if (!ch.connect(addr)) {
                do {
                    awaitReady(selector, key, SelectionKey.OP_CONNECT, deadlineNanos, "连接");
                } while (!ch.finishConnect());
            }

            // HTTP/1.1 GET 请求：Host 头为必填项，docker 引擎不校验取值，使用 localhost.
            // Connection: close 让服务端发完即关，省去 keep-alive 处理；
            // chunked transfer-encoding 由 parse() 解码（Docker 不会因 Connection: close 而退化）.
            String req = "GET " + requestPath + " HTTP/1.1\r\n"
                    + "Host: localhost\r\n"
                    + "Accept: application/json\r\n"
                    + "Connection: close\r\n"
                    + "User-Agent: zfile-monitor/1.0\r\n"
                    + "\r\n";
            ByteBuffer request = ByteBuffer.wrap(req.getBytes(StandardCharsets.ISO_8859_1));
            while (request.hasRemaining()) {
                if (ch.write(request) == 0) {
                    awaitReady(selector, key, SelectionKey.OP_WRITE, deadlineNanos, "发送请求");
                }
            }

            return readResponse(ch, selector, key, deadlineNanos);
        }
    }

    /**
     * 读取响应至 EOF，累计字节数达到上限时停止。
     *
     * @param   ch
     *          已连接的非阻塞 socket channel
     * @param   selector
     *          注册了 ch 的 selector
     * @param   key
     *          ch 在 selector 上的注册
     * @param   deadlineNanos
     *          请求总时限对应的 {@link System#nanoTime()} 截止值
     * @return  解析后的 HTTP 响应
     * @throws IOException
     *          IO 异常、超时或线程被中断
     */
    private HttpResponse readResponse(SocketChannel ch, Selector selector, SelectionKey key, long deadlineNanos)
            throws IOException {
        ByteBuffer buf = ByteBuffer.allocate(8 * 1024);
        // 直接累积字节数据，便于按 HTTP 协议拆 header / body
        java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream(8 * 1024);

        while (true) {
            int n = ch.read(buf);
            if (n < 0) {
                // EOF：服务端关闭半边连接
                break;
            }
            if (n == 0) {
                awaitReady(selector, key, SelectionKey.OP_READ, deadlineNanos, "读取响应");
                continue;
            }
            buf.flip();
            byte[] chunk = new byte[n];
            buf.get(chunk);
            baos.write(chunk);
            buf.clear();

            // 上限保护：截断防止异常大响应耗内存；后续读直接丢弃
            if (baos.size() >= MAX_RESPONSE_BYTES) {
                log.warn("docker.sock 响应超过 {} 字节，截断", MAX_RESPONSE_BYTES);
                break;
            }
        }

        return parse(baos.toByteArray());
    }

    /**
     * 在截止时间前等待 channel 就绪。
     *
     * @param   selector
     *          注册了 channel 的 selector
     * @param   key
     *          channel 在 selector 上的注册
     * @param   operation
     *          等待的操作，取值为 {@link SelectionKey} 的 OP_* 常量
     * @param   deadlineNanos
     *          请求总时限对应的 {@link System#nanoTime()} 截止值
     * @param   phase
     *          当前阶段名称，用于异常信息
     * @throws IOException
     *          超过截止时间（原因为 {@link TimeoutException}）、线程被中断或 select 失败
     */
    private void awaitReady(Selector selector, SelectionKey key, int operation, long deadlineNanos, String phase)
            throws IOException {
        key.interestOps(operation);
        while (true) {
            long remainingNanos = deadlineNanos - System.nanoTime();
            if (remainingNanos <= 0) {
                TimeoutException cause = new TimeoutException(
                        "docker.sock " + phase + "超时（" + timeout.toMillis() + " ms）: " + socketPath);
                throw new IOException(cause.getMessage(), cause);
            }
            // 中断标记存在时 select 立即返回，不检查会空转到截止时间
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedIOException("docker.sock " + phase + "时线程被中断: " + socketPath);
            }
            // select(0) 表示无限等待，剩余时间不足 1 毫秒时按 1 毫秒等待
            if (selector.select(Math.max(1L, TimeUnit.NANOSECONDS.toMillis(remainingNanos))) > 0) {
                selector.selectedKeys().clear();
                return;
            }
        }
    }

    /**
     * 解析 HTTP/1.1 响应并解码 chunked 数据。
     * 非 chunked 响应将头部之后的全部字节作为正文，依赖请求的 Connection: close 确定结束。
     *
     * @param   raw
     *          原始响应字节
     * @return  解析后的 HTTP 响应
     * @throws IOException
     *          解析失败
     */
    static HttpResponse parse(byte[] raw) throws IOException {
        if (raw == null || raw.length == 0) {
            throw new IOException("docker.sock 返回空响应");
        }
        int headerEnd = indexOfHeaderEnd(raw);
        if (headerEnd < 0) {
            throw new IOException("docker.sock 响应非法：未找到 header 终止符");
        }
        String headersPart = new String(raw, 0, headerEnd, StandardCharsets.ISO_8859_1);

        int firstLineEnd = headersPart.indexOf("\r\n");
        String statusLine = firstLineEnd < 0 ? headersPart : headersPart.substring(0, firstLineEnd);
        String[] parts = statusLine.split(" ", 3);
        if (parts.length < 2) {
            throw new IOException("docker.sock 状态行非法: " + statusLine);
        }
        int status;
        try {
            status = Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            throw new IOException("docker.sock 状态码非法: " + parts[1], e);
        }
        String reason = parts.length >= 3 ? parts[2] : "";

        // body 从 \r\n\r\n 之后开始（4 字节）
        int bodyStart = headerEnd + 4;
        int bodyLength = raw.length - bodyStart;
        String body;
        if (isChunkedTransferEncoding(headersPart)) {
            byte[] decoded = decodeChunked(raw, bodyStart, bodyLength);
            body = new String(decoded, StandardCharsets.UTF_8);
        } else {
            body = new String(raw, bodyStart, bodyLength, StandardCharsets.UTF_8);
        }
        return new HttpResponse(status, reason, body);
    }

    /**
     * 在字节流中查找 {@code \r\n\r\n} 的起始位置.
     *
     * @param   raw
     *          原始字节
     * @return  位置索引，未找到时返回 -1
     */
    private static int indexOfHeaderEnd(byte[] raw) {
        for (int i = 0; i + 3 < raw.length; i++) {
            if (raw[i] == '\r' && raw[i + 1] == '\n' && raw[i + 2] == '\r' && raw[i + 3] == '\n') {
                return i;
            }
        }
        return -1;
    }

    /**
     * 判断响应是否使用 chunked 传输编码。
     *
     * @param   headersPart
     *          首部段（不含状态行后的 CRLF 与终止 CRLFCRLF）
     * @return  true 表示需要 chunked 解码
     */
    private static boolean isChunkedTransferEncoding(String headersPart) {
        String lower = headersPart.toLowerCase(java.util.Locale.ROOT);
        int idx = lower.indexOf("\r\ntransfer-encoding:");
        if (idx < 0) {
            return false;
        }
        int valueStart = idx + 2;
        int valueEnd = lower.indexOf("\r\n", valueStart);
        String value = (valueEnd < 0 ? lower.substring(valueStart) : lower.substring(valueStart, valueEnd));
        return value.contains("chunked");
    }

    /**
     * 解码 chunked 响应体，忽略扩展和 trailer；块长度非法或数据不足时抛出 IOException。
     *
     * @param   raw
     *          原始字节
     * @param   offset
     *          body 起始位置
     * @param   length
     *          body 长度（截断时可能小于实际声明）
     * @return  拼接后的 entity body 字节
     * @throws IOException
     *          chunked 格式非法或被截断
     */
    private static byte[] decodeChunked(byte[] raw, int offset, int length) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(length);
        int pos = offset;
        int end = offset + length;
        while (pos < end) {
            int crlf = indexOfCRLF(raw, pos, end);
            if (crlf < 0) {
                throw new IOException("chunked 解析失败：chunk size 行未找到 CRLF");
            }
            String sizeLine = new String(raw, pos, crlf - pos, StandardCharsets.ISO_8859_1);
            // 丢弃可能存在的 chunk-extension（; 之后的内容）
            int semicolon = sizeLine.indexOf(';');
            if (semicolon >= 0) {
                sizeLine = sizeLine.substring(0, semicolon);
            }
            sizeLine = sizeLine.trim();
            int chunkSize;
            try {
                chunkSize = Integer.parseInt(sizeLine, 16);
            } catch (NumberFormatException e) {
                throw new IOException("chunked 解析失败：非法 size '" + sizeLine + "'", e);
            }
            pos = crlf + 2;
            if (chunkSize == 0) {
                // 最后一个 chunk，不解析后续 trailer
                break;
            }
            if (pos + chunkSize > end) {
                throw new IOException("chunked 解析失败：chunk 数据被截断，期望 " + chunkSize + " 字节");
            }
            out.write(raw, pos, chunkSize);
            pos += chunkSize;
            // chunk 数据之后固定跟 CRLF
            if (pos + 1 < end && raw[pos] == '\r' && raw[pos + 1] == '\n') {
                pos += 2;
            }
        }
        return out.toByteArray();
    }

    private static int indexOfCRLF(byte[] raw, int from, int end) {
        for (int i = from; i + 1 < end; i++) {
            if (raw[i] == '\r' && raw[i + 1] == '\n') {
                return i;
            }
        }
        return -1;
    }

}