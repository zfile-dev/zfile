package im.zhaojun.zfile.core.config.security;

import im.zhaojun.zfile.module.user.config.PasswordExpiryInterceptorConfigure;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.handler.MappedInterceptor;
import org.springframework.web.util.ServletRequestPathUtils;

import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Sa-Token 拦截器错误路径匹配")
class SaTokenInterceptorErrorPathTest {

    static Stream<Arguments> interceptors() {
        Supplier<WebMvcConfigurer> saToken = SaTokenConfigure::new;
        Supplier<WebMvcConfigurer> passwordExpiry = PasswordExpiryInterceptorConfigure::new;
        return Stream.of(
                Arguments.of("注解鉴权拦截器", saToken, "/**",
                        List.of("/api/admin/users", "/api/storage/list"), List.of()),
                Arguments.of("管理员权限拦截器", saToken, "/api/admin/**",
                        List.of("/api/admin/users"), List.of("/api/storage/list")),
                Arguments.of("密码过期拦截器", passwordExpiry, "/api/**",
                        List.of("/api/storage/list"), List.of())
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("interceptors")
    @DisplayName("错误转发路径不进入拦截器，业务路径按各自范围匹配")
    void addInterceptors_errorPath_shouldBeExcluded(String name, Supplier<WebMvcConfigurer> configure,
                                                    String includePattern, List<String> matchedPaths,
                                                    List<String> unmatchedPaths) {
        MappedInterceptor interceptor = mappedInterceptor(configure.get(), includePattern);

        assertFalse(matches(interceptor, "/error"));
        assertFalse(matches(interceptor, "/error/detail"));
        matchedPaths.forEach(path -> assertTrue(matches(interceptor, path), path));
        unmatchedPaths.forEach(path -> assertFalse(matches(interceptor, path), path));
    }

    // 以包含路径模式识别拦截器，避免依赖注册顺序。
    private static MappedInterceptor mappedInterceptor(WebMvcConfigurer configure, String includePattern) {
        TestInterceptorRegistry registry = new TestInterceptorRegistry();
        configure.addInterceptors(registry);

        return registry.registeredInterceptors().stream()
                .map(interceptor -> assertInstanceOf(MappedInterceptor.class, interceptor))
                .filter(interceptor -> {
                    String[] patterns = interceptor.getIncludePathPatterns();
                    return patterns != null && Arrays.asList(patterns).contains(includePattern);
                })
                .findFirst()
                .orElseThrow(() -> new AssertionError("未找到包含路径模式 " + includePattern + " 的拦截器"));
    }

    private static boolean matches(MappedInterceptor interceptor, String requestUri) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", requestUri);
        ServletRequestPathUtils.parseAndCache(request);
        return interceptor.matches(request);
    }

    private static final class TestInterceptorRegistry extends InterceptorRegistry {

        private List<Object> registeredInterceptors() {
            return super.getInterceptors();
        }

    }

}