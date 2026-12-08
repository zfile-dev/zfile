package im.zhaojun.zfile.module.monitor.controller;

import im.zhaojun.zfile.core.filter.MDCFilter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.DispatcherServletAutoConfiguration;
import org.springframework.boot.tomcat.autoconfigure.servlet.TomcatServletWebServerAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration;
import org.springframework.boot.web.server.servlet.context.ServletComponentScan;
import org.springframework.boot.web.server.servlet.context.AnnotationConfigServletWebServerApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.MapPropertySource;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Servlet 过滤器异步兼容性")
class AsyncFilterChainSseTest {

    @Test
    @DisplayName("扫描注册的生产过滤器链允许 SSE 异步响应")
    void productionFiltersAllowAsyncStreaming() throws Exception {
        try (var context = new AnnotationConfigServletWebServerApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource(
                    "monitor-stream-test", Map.of("server.port", "0", "server.address", "127.0.0.1")));
            context.register(StreamingConfiguration.class);
            context.refresh();
            int port = context.getWebServer().getPort();
            try (HttpClient client = HttpClient.newHttpClient()) {
                HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/stream-test"))
                        .timeout(Duration.ofSeconds(5)).header("Accept", "text/event-stream").build();
                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                assertEquals(200, response.statusCode());
                assertTrue(response.headers().firstValue("Content-Type").orElse("").contains("text/event-stream"));
                assertTrue(response.body().contains("event:snapshot"));
                assertTrue(response.body().contains("\"ready\":true"));
            }
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ServletComponentScan(basePackageClasses = MDCFilter.class)
    @Import({TomcatServletWebServerAutoConfiguration.class, DispatcherServletAutoConfiguration.class,
            WebMvcAutoConfiguration.class, JacksonAutoConfiguration.class, HttpMessageConvertersAutoConfiguration.class})
    static class StreamingConfiguration {

        @Bean
        StreamingController streamingController() {
            return new StreamingController();
        }

    }

    @RestController
    static class StreamingController {

        @GetMapping(value = "/stream-test", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
        SseEmitter stream() throws Exception {
            SseEmitter emitter = new SseEmitter(3000L);
            emitter.send(SseEmitter.event().name("snapshot").data(Map.of("ready", true)));
            emitter.complete();
            return emitter;
        }

    }

}