package im.zhaojun.zfile.core.config.spring;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.servlet.context.AnnotationConfigServletWebServerApplicationContext;
import org.springframework.boot.web.server.servlet.ServletWebServerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@link WebMvcConfig} 的 Tomcat 连接器配置测试.
 *
 * @author zhaojun
 */
@DisplayName("WebMvcConfig Tomcat 连接器配置")
class WebMvcConfigIntegrationTest {

    @TempDir
    Path temporaryDirectory;

    private AnnotationConfigServletWebServerApplicationContext context;

    @AfterEach
    void tearDown() {
        if (context != null) {
            context.close();
        }
    }

    @Test
    @DisplayName("请求体在上传读取超时内没有新数据时读取失败，处理线程不再阻塞")
    void webServerFactory_stalledRequestBody_shouldFailReadAfterUploadReadTimeout() throws Exception {
        BodyEndpoint endpoint = startServer(Duration.ofSeconds(1));

        try (Socket socket = new Socket("127.0.0.1", context.getWebServer().getPort())) {
            OutputStream out = socket.getOutputStream();
            out.write(("PATCH /body HTTP/1.1\r\nHost: 127.0.0.1\r\nContent-Length: 1048576\r\n\r\n")
                    .getBytes(StandardCharsets.US_ASCII));
            out.write(new byte[4096]);
            out.flush();

            // 连接保持打开且不再发送数据，等同于网络中断但对端未关闭连接。
            assertEquals(4096L, endpoint.bytesRead.get(10, TimeUnit.SECONDS));
        }
    }

    @Test
    @DisplayName("上传读取超时不大于 0 时拒绝启动")
    void webServerFactory_nonPositiveUploadReadTimeout_shouldThrow() {
        WebMvcConfig config = new WebMvcConfig();

        assertThrows(IllegalArgumentException.class, () -> config.webServerFactory(Duration.ZERO));
    }

    private BodyEndpoint startServer(Duration uploadReadTimeout) throws Exception {
        TomcatServletWebServerFactory factory =
                (TomcatServletWebServerFactory) new WebMvcConfig().webServerFactory(uploadReadTimeout);
        factory.setPort(0);
        factory.setAddress(InetAddress.getByName("127.0.0.1"));
        factory.setBaseDirectory(temporaryDirectory.toFile());
        BodyEndpoint endpoint = new BodyEndpoint();

        context = new AnnotationConfigServletWebServerApplicationContext();
        context.register(WebConfiguration.class);
        context.registerBean(ServletWebServerFactory.class, () -> factory);
        context.registerBean("dispatcherServlet", DispatcherServlet.class, () -> new DispatcherServlet(context));
        context.registerBean(BodyEndpoint.class, () -> endpoint);
        context.refresh();
        return endpoint;
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    static class WebConfiguration {

    }

    @RestController
    static class BodyEndpoint {

        /**
         * 读取失败前已收到的请求体字节数.
         */
        private final CompletableFuture<Long> bytesRead = new CompletableFuture<>();

        /**
         * 读取请求体直到连接出错，记录出错前收到的字节数.
         *
         * @param   request
         *          HTTP 请求
         */
        @PatchMapping("/body")
        public void read(HttpServletRequest request) {
            long count = 0;
            byte[] buffer = new byte[8192];
            try (InputStream in = request.getInputStream()) {
                int read;
                while ((read = in.read(buffer)) != -1) {
                    count += read;
                }
            } catch (IOException e) {
                bytesRead.complete(count);
            }
        }

    }

}