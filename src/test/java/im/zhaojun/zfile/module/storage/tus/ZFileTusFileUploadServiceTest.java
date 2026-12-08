package im.zhaojun.zfile.module.storage.tus;

import im.zhaojun.zfile.core.exception.ErrorPageUrlProvider;
import im.zhaojun.zfile.core.exception.GlobalExceptionHandler;
import im.zhaojun.zfile.core.exception.SpaFallbackRenderer;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import me.desair.tus.server.HttpHeader;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.servlet.context.AnnotationConfigServletWebServerApplicationContext;
import org.springframework.boot.web.server.servlet.ServletWebServerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.nio.charset.StandardCharsets;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

@DisplayName("tus 真实 HTTP 响应")
class ZFileTusFileUploadServiceTest {

    @TempDir
    Path temporaryDirectory;

    private AnnotationConfigServletWebServerApplicationContext context;

    private URI uploadUri;

    @BeforeEach
    void setUp() throws Exception {
        TusUploadServiceManager serviceManager = new TusUploadServiceManager();
        serviceManager.refresh(temporaryDirectory.resolve("uploads").toString(), 60000L, 1048576L);
        TomcatServletWebServerFactory factory = new TomcatServletWebServerFactory(0);
        factory.setAddress(InetAddress.getByName("127.0.0.1"));
        factory.setBaseDirectory(temporaryDirectory.resolve("tomcat").toFile());

        context = new AnnotationConfigServletWebServerApplicationContext();
        context.getEnvironment().setActiveProfiles("test");
        context.register(WebConfiguration.class);
        context.registerBean(ServletWebServerFactory.class, () -> factory);
        context.registerBean("dispatcherServlet", DispatcherServlet.class, () -> new DispatcherServlet(context));
        context.registerBean(TusEndpoint.class, () -> new TusEndpoint(serviceManager));
        context.registerBean(GlobalExceptionHandler.class);
        context.registerBean(ErrorPageUrlProvider.class, () -> mock(ErrorPageUrlProvider.class));
        context.registerBean(SpaFallbackRenderer.class, () -> mock(SpaFallbackRenderer.class));
        context.refresh();
        uploadUri = URI.create("http://127.0.0.1:" + context.getWebServer().getPort()
                + TusUploadConstant.DEFAULT_UPLOAD_URI);
    }

    @AfterEach
    void tearDown() {
        if (context != null) {
            context.close();
        }
    }

    @Nested
    @DisplayName("创建上传会话")
    class CreationTest {

        @Test
        @DisplayName("超过上限时客户端实际收到完整中文 JSON")
        void process_postExceedsLimit_shouldSendJsonWithCorrectLength() throws Exception {
            HttpResponse<byte[]> response = createUpload(1048577);

            assertEquals(413, response.statusCode());
            assertEquals("1.0.0", response.headers().firstValue(HttpHeader.TUS_RESUMABLE).orElseThrow());
            assertNotEquals(0, response.body().length);
            assertEquals(response.body().length,
                    response.headers().firstValueAsLong("Content-Length").orElseThrow());
            assertEquals("application/json;charset=UTF-8",
                    response.headers().firstValue("Content-Type").orElseThrow());
            var body = JsonUtil.parseNode(new String(response.body(), StandardCharsets.UTF_8));
            assertEquals("41073", body.path("code").asText());
            assertEquals("文件超过系统限制，单文件上限 1 MB", body.path("msg").asText());
        }

        @Test
        @DisplayName("恰好等于上限时仍返回无正文的正常创建响应")
        void process_postAtLimit_shouldKeepEmptyCreationResponse() throws Exception {
            HttpResponse<byte[]> response = createUpload(1048576);

            assertEquals(201, response.statusCode());
            assertEquals(0, response.body().length);
            assertEquals(0, response.headers().firstValueAsLong("Content-Length").orElseThrow());
            assertTrue(response.headers().firstValue("Location").isPresent());
        }

    }

    private HttpResponse<byte[]> createUpload(long length) throws Exception {
        try (HttpClient client = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(5))
                .build()) {
            HttpRequest request = HttpRequest.newBuilder(uploadUri)
                    .timeout(Duration.ofSeconds(10))
                    .header(HttpHeader.TUS_RESUMABLE, "1.0.0")
                    .header(HttpHeader.UPLOAD_LENGTH, Long.toString(length))
                    .POST(HttpRequest.BodyPublishers.noBody())
                    .build();
            return client.send(request, HttpResponse.BodyHandlers.ofByteArray());
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    static class WebConfiguration {

    }

    @RestController
    static class TusEndpoint {

        private final TusUploadServiceManager serviceManager;

        TusEndpoint(TusUploadServiceManager serviceManager) {
            this.serviceManager = serviceManager;
        }

        /**
         * 将 HTTP 请求交给应用配置的 tus 服务。
         *
         * @param   request
         *          创建上传会话请求
         * @param   response
         *          HTTP 响应
         * @throws  Exception
         *          tus 协议处理失败
         */
        @PostMapping(TusUploadConstant.DEFAULT_UPLOAD_URI)
        public void upload(HttpServletRequest request, HttpServletResponse response) throws Exception {
            serviceManager.currentService().process(request, response, "7");
        }

    }

}