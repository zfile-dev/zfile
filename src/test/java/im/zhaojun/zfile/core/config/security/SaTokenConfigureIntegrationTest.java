package im.zhaojun.zfile.core.config.security;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.config.SaTokenConfig;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.context.SaTokenContextForThreadLocal;
import cn.dev33.satoken.context.mock.SaTokenContextMockUtil;
import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.dao.SaTokenDaoDefaultImpl;
import cn.dev33.satoken.servlet.util.SaTokenContextJakartaServletUtil;
import cn.dev33.satoken.spring.SaTokenContextRegister;
import cn.dev33.satoken.stp.StpLogic;
import cn.dev33.satoken.stp.StpUtil;
import im.zhaojun.zfile.core.exception.ErrorPageUrlProvider;
import im.zhaojun.zfile.core.exception.GlobalExceptionHandler;
import im.zhaojun.zfile.core.exception.SpaFallbackRenderer;
import im.zhaojun.zfile.testutil.SaTokenContextTestSupport;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.DispatcherServletAutoConfiguration;
import org.springframework.boot.tomcat.autoconfigure.servlet.TomcatServletWebServerAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration;
import org.springframework.boot.web.server.servlet.context.AnnotationConfigServletWebServerApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.MapPropertySource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

@DisplayName("SSE 异步派发鉴权集成")
class SaTokenConfigureIntegrationTest {

    private SaTokenConfig previousConfig;

    private SaTokenDao previousDao;

    private SaTokenContext previousContext;

    private StpLogic previousStpLogic;

    private SaTokenDaoDefaultImpl tokenDao;

    private SaTokenContextTestSupport contextSupport;

    @BeforeEach
    void setUp() {
        previousConfig = SaManager.getConfig();
        previousDao = SaManager.getSaTokenDao();
        previousContext = SaManager.getSaTokenContext();
        previousStpLogic = StpUtil.getStpLogic();
        contextSupport = new SaTokenContextTestSupport();
        SaTokenConfig config = new SaTokenConfig().setTokenName("zfile-token")
                .setIsReadCookie(false).setIsPrint(false);
        tokenDao = new SaTokenDaoDefaultImpl();
        SaManager.setConfig(config);
        SaManager.setSaTokenDao(tokenDao);
        SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
        StpUtil.setStpLogic(new StpLogic(StpUtil.TYPE).setConfig(config));
    }

    @AfterEach
    void tearDown() {
        SaTokenContextMockUtil.clearContext();
        StpUtil.setStpLogic(previousStpLogic);
        SaManager.setConfig(previousConfig);
        SaManager.setSaTokenDao(previousDao);
        SaManager.setSaTokenContext(previousContext);
        contextSupport.close();
        tokenDao.destroy();
    }

    @ParameterizedTest(name = "响应不可用={0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("受保护 SSE 正常完成或响应不可用时，异步收尾经过鉴权并保留已发送数据")
    void protectedStreamCompletesAfterAsyncAuthorization(boolean unusableResponse) throws Exception {
        try (var context = new AnnotationConfigServletWebServerApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource(
                    "authenticated-stream-test", Map.of("server.port", "0", "server.address", "127.0.0.1")));
            context.register(StreamingConfiguration.class);
            context.refresh();
            String token = login();
            int port = context.getWebServer().getPort();
            StreamingController controller = context.getBean(StreamingController.class);
            try (HttpClient client = HttpClient.newHttpClient()) {
                HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/stream-test"))
                        .timeout(Duration.ofSeconds(5)).header("Accept", MediaType.TEXT_EVENT_STREAM_VALUE)
                        .header("zfile-token", token).build();
                var responseFuture = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
                assertTrue(controller.subscribed.await(5, TimeUnit.SECONDS), "受保护的订阅必须成功建立");
                controller.finish(unusableResponse);
                HttpResponse<String> response = responseFuture.get(5, TimeUnit.SECONDS);

                assertEquals(200, response.statusCode());
                assertEquals("event:snapshot\ndata: {\"ready\":true}\n\n", response.body());
                assertTrue(controller.asyncAuthorized.await(5, TimeUnit.SECONDS), "异步收尾必须通过生产鉴权拦截器");
            }
        }
    }

    private String login() {
        SaTokenContextJakartaServletUtil.setContext(new MockHttpServletRequest(), new MockHttpServletResponse());
        try {
            StpUtil.login(1);
            return StpUtil.getTokenValue();
        } finally {
            SaTokenContextMockUtil.clearContext();
        }
    }

    @Configuration(proxyBeanMethods = false)
    @Import({TomcatServletWebServerAutoConfiguration.class, DispatcherServletAutoConfiguration.class,
            WebMvcAutoConfiguration.class, JacksonAutoConfiguration.class, HttpMessageConvertersAutoConfiguration.class,
            SaTokenContextRegister.class, GlobalExceptionHandler.class})
    static class StreamingConfiguration implements WebMvcConfigurer {

        private final StreamingController controller = new StreamingController();

        @Bean
        ErrorPageUrlProvider errorPageUrlProvider() {
            return mock(ErrorPageUrlProvider.class);
        }

        @Bean
        SpaFallbackRenderer spaFallbackRenderer() {
            return mock(SpaFallbackRenderer.class);
        }

        @Bean
        StreamingController streamingController() {
            return controller;
        }

        @Override
        public void addInterceptors(InterceptorRegistry registry) {
            new SaTokenConfigure().addInterceptors(registry);
            registry.addInterceptor(new HandlerInterceptor() {

                @Override
                public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                    if (request.getDispatcherType() == DispatcherType.ASYNC) {
                        controller.asyncAuthorized.countDown();
                    }
                    return true;
                }

            });
        }

    }

    @RestController
    static class StreamingController {

        private final CountDownLatch asyncAuthorized = new CountDownLatch(1);

        private final CountDownLatch subscribed = new CountDownLatch(1);

        private volatile SseEmitter emitter;

        @SaCheckLogin
        @GetMapping(value = "/stream-test", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
        SseEmitter stream() throws IOException {
            emitter = new SseEmitter(0L);
            emitter.send(SseEmitter.event().name("snapshot").data(Map.of("ready", true)));
            subscribed.countDown();
            return emitter;
        }

        void finish(boolean unusableResponse) {
            if (unusableResponse) {
                emitter.completeWithError(new AsyncRequestNotUsableException("异步响应写入失败", new IOException("Broken pipe")));
            } else {
                emitter.complete();
            }
        }

    }

}