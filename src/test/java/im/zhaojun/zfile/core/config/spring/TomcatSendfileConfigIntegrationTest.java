package im.zhaojun.zfile.core.config.spring;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.web.server.autoconfigure.ServerProperties;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.servlet.context.AnnotationConfigServletWebServerApplicationContext;
import org.springframework.boot.web.server.servlet.ServletWebServerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link TomcatSendfileConfig} 测试. 被测接口返回的文件资源记录内容被读取的次数：Tomcat 以 sendfile 发送时
 * 自行打开文件，资源内容不会被读取；由 Spring 复制时读取一次.
 *
 * @author zhaojun
 */
@DisplayName("Tomcat sendfile 发送本地文件")
class TomcatSendfileConfigIntegrationTest {

    private static final int LARGE_SIZE = 1024 * 1024;

    @TempDir
    Path temporaryDirectory;

    private final byte[] largeContent = new byte[LARGE_SIZE];

    private AnnotationConfigServletWebServerApplicationContext context;

    private FileEndpoint endpoint;

    private HttpClient client;

    @BeforeEach
    void setUp() throws Exception {
        new Random(7).nextBytes(largeContent);
        Path files = Files.createDirectories(temporaryDirectory.resolve("files"));
        Files.write(files.resolve("large.bin"), largeContent);
        Files.write(files.resolve("small.bin"),
                Arrays.copyOf(largeContent, (int) TomcatSendfileConfig.MIN_SENDFILE_SIZE - 1));

        TomcatServletWebServerFactory factory = new TomcatServletWebServerFactory(0);
        factory.setAddress(InetAddress.getByName("127.0.0.1"));
        factory.setBaseDirectory(temporaryDirectory.resolve("tomcat").toFile());
        ServerProperties serverProperties = new ServerProperties();
        serverProperties.getCompression().setEnabled(true);
        endpoint = new FileEndpoint(files);

        context = new AnnotationConfigServletWebServerApplicationContext();
        context.register(WebConfiguration.class, TomcatSendfileConfig.class);
        context.registerBean(ServerProperties.class, () -> serverProperties);
        context.registerBean(ServletWebServerFactory.class, () -> factory);
        context.registerBean("dispatcherServlet", DispatcherServlet.class, () -> new DispatcherServlet(context));
        context.registerBean(FileEndpoint.class, () -> endpoint);
        context.registerBean(WrappingFilter.class, WrappingFilter::new);
        context.refresh();
        client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    }

    @AfterEach
    void tearDown() {
        if (client != null) {
            client.close();
        }
        if (context != null) {
            context.close();
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "直接请求, /files/large.bin, ''",
            "内部转发, /forward/large.bin, ''",
            "请求属性只保存在包装请求中, /files/large.bin, X-Wrap-Request"
    })
    @DisplayName("GET 请求不小于阈值的非压缩类型文件时由 Tomcat 发送，应用不读取文件内容")
    void get_largeFile_shouldBeSentByTomcat(String scenario, String path, String header) throws Exception {
        HttpResponse<byte[]> response = client.send(request(path, header).GET().build(), HttpResponse.BodyHandlers.ofByteArray());

        assertEquals(200, response.statusCode());
        assertArrayEquals(largeContent, response.body());
        assertEquals(0, endpoint.contentReads.get());
    }

    @Test
    @DisplayName("单个区段请求由 Tomcat 发送区段内容，响应头与 Spring 写出的一致")
    void get_singleRange_shouldBeSentByTomcat() throws Exception {
        HttpResponse<byte[]> response = client.send(request("/files/large.bin", "")
                .header("Range", "bytes=100000-299999").GET().build(), HttpResponse.BodyHandlers.ofByteArray());

        assertEquals(206, response.statusCode());
        assertEquals("bytes 100000-299999/" + LARGE_SIZE, response.headers().firstValue("Content-Range").orElseThrow());
        assertArrayEquals(Arrays.copyOfRange(largeContent, 100000, 300000), response.body());
        assertEquals(0, endpoint.contentReads.get());
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "完整文件, '', 200, 0, 1048576",
            "单个区段, bytes=100000-299999, 206, 100000, 300000"
    })
    @DisplayName("异步文件响应由 Spring 复制内容，完整文件和单个区段均能接收完成")
    void get_asyncFile_shouldCopyContent(String scenario, String range, int expectedStatus, int start, int end)
            throws Exception {
        HttpRequest.Builder builder = request("/async/files/large.bin", "");
        if (!range.isEmpty()) {
            builder.header("Range", range);
        }
        CompletableFuture<HttpResponse<byte[]>> pending = client.sendAsync(builder.GET().build(),
                HttpResponse.BodyHandlers.ofByteArray());
        HttpResponse<byte[]> response;
        try {
            response = pending.get(10, TimeUnit.SECONDS);
        } finally {
            pending.cancel(true);
        }

        assertEquals(expectedStatus, response.statusCode());
        assertEquals(end - start, response.headers().firstValueAsLong("Content-Length").orElseThrow());
        assertArrayEquals(Arrays.copyOfRange(largeContent, start, end), response.body());
        assertEquals(1, endpoint.contentReads.get());
        if (!range.isEmpty()) {
            assertEquals("bytes " + start + '-' + (end - 1) + '/' + LARGE_SIZE,
                    response.headers().firstValue("Content-Range").orElseThrow());
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "小于阈值, /files/small.bin, application/octet-stream, ''",
            "属于响应压缩类型, /files/large.bin, text/plain, ''",
            "响应被应用包装, /files/large.bin, application/octet-stream, X-Wrap-Response"
    })
    @DisplayName("不满足 sendfile 条件时由 Spring 复制文件内容")
    void get_sendfileNotApplicable_shouldCopyContent(String scenario, String path, String type, String header) throws Exception {
        HttpResponse<byte[]> response = client.send(request(path + "?type=" + type, header).GET().build(),
                HttpResponse.BodyHandlers.ofByteArray());

        assertEquals(200, response.statusCode());
        assertArrayEquals(Files.readAllBytes(endpoint.directory.resolve(Path.of(path).getFileName())), response.body());
        assertEquals(1, endpoint.contentReads.get());
    }

    @Test
    @DisplayName("HEAD 请求不交给 sendfile，响应头之后不发送文件内容")
    void head_largeFile_shouldNotSendContent() throws Exception {
        byte[] received;
        try (Socket socket = new Socket("127.0.0.1", context.getWebServer().getPort())) {
            socket.setSoTimeout(10000);
            // 同一连接上紧接着发送 GET，HEAD 响应头之后的数据必须是 GET 的响应。
            socket.getOutputStream().write(("HEAD /files/large.bin HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n"
                    + "GET /files/small.bin HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: close\r\n\r\n")
                    .getBytes(StandardCharsets.US_ASCII));
            received = socket.getInputStream().readAllBytes();
        }

        String text = new String(received, StandardCharsets.ISO_8859_1);
        int headEnd = text.indexOf("\r\n\r\n") + 4;
        assertTrue(text.startsWith("HTTP/1.1 200"));
        assertTrue(text.substring(0, headEnd).contains("Content-Length: " + LARGE_SIZE));
        assertTrue(text.startsWith("HTTP/1.1 200", headEnd));
        int getBodyStart = text.indexOf("\r\n\r\n", headEnd) + 4;
        assertArrayEquals(Files.readAllBytes(endpoint.directory.resolve("small.bin")),
                Arrays.copyOfRange(received, getBodyStart, received.length));
    }

    private HttpRequest.Builder request(String path, String header) {
        // 响应头声明的长度与实际发送的数据不符时客户端会一直等待，超时使测试失败而不是挂起。
        HttpRequest.Builder builder = HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + context.getWebServer().getPort() + path)).timeout(Duration.ofSeconds(10));
        return header.isEmpty() ? builder : builder.header(header, "true");
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    static class WebConfiguration {

    }

    @RestController
    static class FileEndpoint {

        private final Path directory;

        private final AtomicInteger contentReads = new AtomicInteger();

        FileEndpoint(Path directory) {
            this.directory = directory;
        }

        @GetMapping("/files/{name}")
        public ResponseEntity<Resource> file(@PathVariable String name,
                                             @RequestParam(defaultValue = "application/octet-stream") String type) {
            Resource resource = new FileSystemResource(directory.resolve(name)) {

                @Override
                public InputStream getInputStream() throws IOException {
                    contentReads.incrementAndGet();
                    return super.getInputStream();
                }

            };
            return ResponseEntity.ok().contentType(MediaType.parseMediaType(type)).body(resource);
        }

        @GetMapping("/async/files/{name}")
        public CompletableFuture<ResponseEntity<Resource>> asyncFile(@PathVariable String name) {
            return CompletableFuture.completedFuture(file(name, "application/octet-stream"));
        }

        @GetMapping("/forward/{name}")
        public void forward(@PathVariable String name, HttpServletRequest request, HttpServletResponse response)
                throws ServletException, IOException {
            request.getRequestDispatcher("/files/" + name).forward(request, response);
        }

    }

    /**
     * 按请求头包装响应，或包装请求并把写入的请求属性只保存在包装对象中.
     */
    static class WrappingFilter extends OncePerRequestFilter {

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            HttpServletRequest filteredRequest = request.getHeader("X-Wrap-Request") == null
                    ? request : new LocalAttributeRequest(request);
            HttpServletResponse filteredResponse = request.getHeader("X-Wrap-Response") == null
                    ? response : new HttpServletResponseWrapper(response);
            chain.doFilter(filteredRequest, filteredResponse);
        }

    }

    static class LocalAttributeRequest extends HttpServletRequestWrapper {

        private final Map<String, Object> attributes = new HashMap<>();

        LocalAttributeRequest(HttpServletRequest request) {
            super(request);
        }

        @Override
        public Object getAttribute(String name) {
            return attributes.containsKey(name) ? attributes.get(name) : super.getAttribute(name);
        }

        @Override
        public void setAttribute(String name, Object value) {
            attributes.put(name, value);
        }

    }

}