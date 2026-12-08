package im.zhaojun.zfile.core.util;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.servlet.context.AnnotationConfigServletWebServerApplicationContext;
import org.springframework.boot.web.server.servlet.ServletWebServerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.filter.CharacterEncodingFilter;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.config.annotation.PathMatchConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.util.UrlPathHelper;

import java.net.InetAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("本地代理下载转发保留文件路径")
class LocalProxyDownloadUtilsIntegrationTest {

    @TempDir
    static Path temporaryDirectory;

    private static AnnotationConfigServletWebServerApplicationContext pathPatternContext;

    private static AnnotationConfigServletWebServerApplicationContext antPathMatcherContext;

    private static HttpClient client;

    @BeforeAll
    static void setUp() throws Exception {
        pathPatternContext = startServer("path-pattern", WebConfiguration.class);
        antPathMatcherContext = startServer("ant-path-matcher", AntPathMatcherConfiguration.class);
        client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    }

    @AfterAll
    static void tearDown() {
        if (client != null) {
            client.close();
        }
        if (pathPatternContext != null) {
            pathPatternContext.close();
        }
        if (antPathMatcherContext != null) {
            antPathMatcherContext.close();
        }
    }

    private static AnnotationConfigServletWebServerApplicationContext startServer(String name,
            Class<?> webConfiguration) throws Exception {
        TomcatServletWebServerFactory factory = new TomcatServletWebServerFactory(0);
        factory.setAddress(InetAddress.getByName("127.0.0.1"));
        factory.setBaseDirectory(temporaryDirectory.resolve(name).toFile());

        AnnotationConfigServletWebServerApplicationContext context = new AnnotationConfigServletWebServerApplicationContext();
        context.register(webConfiguration, DownloadEndpoint.class);
        context.registerBean(ServletWebServerFactory.class, () -> factory);
        context.registerBean("dispatcherServlet", DispatcherServlet.class, () -> new DispatcherServlet(context));
        context.refresh();
        return context;
    }

    @ParameterizedTest(name = "AntPathMatcher={0}, 转发={1}, 文件={3}")
    @MethodSource("downloadPaths")
    @DisplayName("两种路径匹配策略下直接访问和同源转发均保留文件路径及签名")
    void download_preservesFilePathAndSignature(boolean antPathMatcher, boolean forward, String encodedName,
            String expectedName) throws Exception {
        AnnotationConfigServletWebServerApplicationContext context = antPathMatcher
                ? antPathMatcherContext : pathPatternContext;
        String downloadUrl = "https://zfile.example/pd/local/docs/" + encodedName + "?signature=a%2Bb%26c";
        String requestUrl = "http://127.0.0.1:" + context.getWebServer().getPort()
                + (forward ? "/download?url=" + URLEncoder.encode(downloadUrl, StandardCharsets.UTF_8)
                : "/pd/local/docs/" + encodedName + "?signature=a%2Bb%26c");

        HttpResponse<String> response = client.send(HttpRequest.newBuilder(URI.create(requestUrl))
                .timeout(Duration.ofSeconds(5)).GET().build(), HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode());
        assertEquals("docs/" + expectedName + "|a+b&c", response.body());
    }

    private static Stream<Arguments> downloadPaths() {
        return Stream.of(
                new String[]{"report%23final.txt", "report#final.txt"},
                new String[]{"report%3Ffinal.txt", "report?final.txt"},
                new String[]{"report%2523final.txt", "report%23final.txt"},
                new String[]{"%E4%B8%AD%E6%96%87%20%2B%23.txt", "中文 +#.txt"},
                new String[]{"a%2Bb%26c%3Dd.txt", "a+b&c=d.txt"},
                new String[]{"100%25%20done.txt", "100% done.txt"},
                new String[]{"semi%3Bparam%3Dvalue.txt", "semi;param=value.txt"},
                new String[]{"brackets%5B1%5D%7B2%7D.txt", "brackets[1]{2}.txt"},
                new String[]{"%21%24%27%28%29%2A%2C%40%3A%7E.txt", "!$'()*,@:~.txt"},
                new String[]{"quotes%22%3C%3E%7C.txt", "quotes\"<>|.txt"},
                new String[]{"%F0%9F%93%81%F0%A0%AE%B7.txt", "📁𠮷.txt"},
                new String[]{"folder%23%3B%20%2B/file%3F%26%2523.txt", "folder#; +/file?&%23.txt"},
                new String[]{"literal%252F%255C.txt", "literal%2F%5C.txt"},
                new String[]{".hidden%23%20file.txt", ".hidden# file.txt"}
        ).flatMap(path -> Stream.of(false, true).flatMap(antPathMatcher -> Stream.of(false, true)
                .map(forward -> Arguments.of(antPathMatcher, forward, path[0], path[1]))));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    static class WebConfiguration {

    }

    /**
     * 与生产配置 {@code spring.mvc.pathmatch.matching-strategy=ant_path_matcher} 一致的路径匹配方式。
     * 该方式按请求字符编码解码路径，生产由 Spring Boot 注册的 CharacterEncodingFilter 设为 UTF-8。
     */
    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    static class AntPathMatcherConfiguration implements WebMvcConfigurer {

        @Bean
        CharacterEncodingFilter characterEncodingFilter() {
            return new CharacterEncodingFilter(StandardCharsets.UTF_8.name(), true);
        }

        @Override
        public void configurePathMatch(PathMatchConfigurer configurer) {
            UrlPathHelper urlPathHelper = new UrlPathHelper();
            urlPathHelper.setAlwaysUseFullPath(true);
            configurer.setPathMatcher(new AntPathMatcher());
            configurer.setUrlPathHelper(urlPathHelper);
        }

    }

    @RestController
    static class DownloadEndpoint {

        @GetMapping("/download")
        public void forward(@RequestParam String url, HttpServletRequest request, HttpServletResponse response)
                throws Exception {
            String dispatchPath = LocalProxyDownloadUtils.resolveSameOriginProxyDispatchPath(url,
                    "https://zfile.example");
            request.getRequestDispatcher(dispatchPath).forward(request, response);
        }

        @GetMapping(value = "/pd/local/**", produces = "text/plain;charset=UTF-8")
        public String download(@RequestParam String signature) {
            return SpringMvcUtils.getExtractPathWithinPattern() + "|" + signature;
        }

    }

}