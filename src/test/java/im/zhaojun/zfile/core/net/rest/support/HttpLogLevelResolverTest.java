package im.zhaojun.zfile.core.net.rest.support;

import im.zhaojun.zfile.core.net.rest.config.RestClientProfile;
import im.zhaojun.zfile.core.net.rest.enums.HttpLogLevel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * HttpLogLevelResolver 日志级别解析工具测试类。
 */
@DisplayName("HttpLogLevelResolver 日志级别解析测试")
class HttpLogLevelResolverTest {

    @Nested
    @DisplayName("Profile 显式配置优先级测试")
    class ProfileLevelPriorityTest {

        @ParameterizedTest
        @EnumSource(HttpLogLevel.class)
        @DisplayName("Profile 显式配置的级别应原样返回")
        void profileExplicitLevel_shouldBeReturned(HttpLogLevel level) {
            RestClientProfile profile = RestClientProfile.builder()
                    .logLevel(level)
                    .build();

            HttpLogLevel result = HttpLogLevelResolver.resolve(profile);

            assertThat(result).isEqualTo(level);
        }

    }

    @Nested
    @DisplayName("默认级别回退测试")
    class DefaultLevelFallbackTest {

        @Test
        @DisplayName("Profile 未配置时应使用默认值 BASIC")
        void profileNotSet_shouldUseDefault() {
            RestClientProfile profile = RestClientProfile.builder().build();

            HttpLogLevel result = HttpLogLevelResolver.resolve(profile);

            // 默认值是 BASIC
            assertThat(result).isEqualTo(RestClientProfile.DEFAULT_LOG_LEVEL);
            assertThat(result).isEqualTo(HttpLogLevel.BASIC);
        }

    }

    @ParameterizedTest(name = "logLevel={0}, maxLogLevel={1} -> {2}")
    @CsvSource(nullValues = "null", value = {
            "BASIC, BODY, BASIC",
            "HEADERS, HEADERS, HEADERS",
            "BODY, BASIC, BASIC",
            "BODY, NONE, NONE",
            "BODY, null, BODY"
    })
    @DisplayName("maxLogLevel 为上限：解析级别超过上限时取上限，未设置上限时不约束")
    void resolve_shouldCapAtMaxLogLevel(HttpLogLevel logLevel, HttpLogLevel maxLogLevel, HttpLogLevel expected) {
        RestClientProfile profile = RestClientProfile.builder()
                .logLevel(logLevel)
                .maxLogLevel(maxLogLevel)
                .build();

        assertThat(HttpLogLevelResolver.resolve(profile)).isEqualTo(expected);
    }

}