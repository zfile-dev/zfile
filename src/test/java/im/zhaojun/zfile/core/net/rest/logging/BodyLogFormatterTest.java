package im.zhaojun.zfile.core.net.rest.logging;

import im.zhaojun.zfile.core.net.rest.config.RestClientProfile;
import im.zhaojun.zfile.core.net.rest.logging.BodyLogFormatter.BodyLogResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * BodyLogFormatter Body 日志格式化工具测试类。
 */
@DisplayName("BodyLogFormatter Body 日志格式化测试")
class BodyLogFormatterTest {

    /**
     * 创建默认配置的 RestClientProfile。
     */
    private RestClientProfile defaultProfile() {
        return RestClientProfile.builder()
                .logMaxBody(2048)
                .build();
    }

    /**
     * 创建指定最大长度的 RestClientProfile。
     */
    private RestClientProfile profileWithMaxBody(int maxBody) {
        return RestClientProfile.builder()
                .logMaxBody(maxBody)
                .build();
    }

    @Nested
    @DisplayName("空 Body 处理测试")
    class EmptyBodyTest {

        @Test
        @DisplayName("null Body 应返回空结果")
        void nullBody_shouldReturnEmptyResult() {
            BodyLogResult result = BodyLogFormatter.format(null, MediaType.TEXT_PLAIN, defaultProfile());

            assertThat(result.mode()).isEqualTo("plain");
            assertThat(result.length()).isEqualTo(0);
            assertThat(result.truncated()).isFalse();
            assertThat(result.payload()).isEmpty();
        }

        @Test
        @DisplayName("空字节数组应返回空结果")
        void emptyBody_shouldReturnEmptyResult() {
            BodyLogResult result = BodyLogFormatter.format(new byte[0], MediaType.TEXT_PLAIN, defaultProfile());

            assertThat(result.mode()).isEqualTo("plain");
            assertThat(result.length()).isEqualTo(0);
            assertThat(result.truncated()).isFalse();
            assertThat(result.payload()).isEmpty();
        }

    }

    @Nested
    @DisplayName("纯二进制类型跳过测试")
    class PureBinarySkipTest {

        @Test
        @DisplayName("image/png 应返回 [binary stream] 并跳过内容")
        void imagePng_shouldSkip() {
            byte[] body = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47};
            BodyLogResult result = BodyLogFormatter.format(body, MediaType.IMAGE_PNG, defaultProfile());

            assertThat(result.mode()).isEqualTo("skipped");
            assertThat(result.length()).isEqualTo(4);
            assertThat(result.truncated()).isFalse();
            assertThat(result.payload()).isEqualTo("[binary stream]");
        }

        @Test
        @DisplayName("application/octet-stream 应返回 [binary stream] 并跳过内容")
        void octetStream_shouldSkip() {
            byte[] body = new byte[100];
            BodyLogResult result = BodyLogFormatter.format(body, MediaType.APPLICATION_OCTET_STREAM, defaultProfile());

            assertThat(result.mode()).isEqualTo("skipped");
            assertThat(result.payload()).isEqualTo("[binary stream]");
        }

        @Test
        @DisplayName("video/mp4 应返回 [binary stream] 并跳过内容")
        void videoMp4_shouldSkip() {
            byte[] body = new byte[1000];
            BodyLogResult result = BodyLogFormatter.format(body, MediaType.parseMediaType("video/mp4"), defaultProfile());

            assertThat(result.mode()).isEqualTo("skipped");
            assertThat(result.payload()).isEqualTo("[binary stream]");
        }

    }

    @Nested
    @DisplayName("文本内容格式化测试")
    class TextContentTest {

        @Test
        @DisplayName("text/plain 应以 plain 模式输出")
        void textPlain_shouldOutputAsPlain() {
            byte[] body = "Hello, World!".getBytes(StandardCharsets.UTF_8);
            BodyLogResult result = BodyLogFormatter.format(body, MediaType.TEXT_PLAIN, defaultProfile());

            assertThat(result.mode()).isEqualTo("plain");
            assertThat(result.length()).isEqualTo(body.length);
            assertThat(result.truncated()).isFalse();
            assertThat(result.payload()).isEqualTo("Hello, World!");
        }

        @Test
        @DisplayName("application/json 应以 plain 模式输出")
        void applicationJson_shouldOutputAsPlain() {
            String json = "{\"name\": \"测试\", \"value\": 123}";
            byte[] body = json.getBytes(StandardCharsets.UTF_8);
            BodyLogResult result = BodyLogFormatter.format(body, MediaType.APPLICATION_JSON, defaultProfile());

            assertThat(result.mode()).isEqualTo("plain");
            assertThat(result.payload()).isEqualTo(json);
        }

        @Test
        @DisplayName("application/json 应脱敏敏感字段")
        void applicationJson_shouldMaskSensitiveFields() {
            String json = "{\"access_token\":\"token-value\",\"profile\":{\"client_secret\":\"secret-value\"},\"name\":\"zfile\"}";
            byte[] body = json.getBytes(StandardCharsets.UTF_8);
            BodyLogResult result = BodyLogFormatter.format(body, MediaType.APPLICATION_JSON, defaultProfile());

            assertThat(result.mode()).isEqualTo("plain");
            assertThat(result.payload()).contains("\"access_token\":\"***\"");
            assertThat(result.payload()).contains("\"client_secret\":\"***\"");
            assertThat(result.payload()).contains("\"name\":\"zfile\"");
            assertThat(result.payload()).doesNotContain("token-value", "secret-value");
        }

        @Test
        @DisplayName("表单 Body 应脱敏敏感字段")
        void formBody_shouldMaskSensitiveFields() {
            String form = "client_id=abc&client_secret=secret-value&code=auth-code&grant_type=authorization_code";
            byte[] body = form.getBytes(StandardCharsets.UTF_8);
            BodyLogResult result = BodyLogFormatter.format(body, MediaType.APPLICATION_FORM_URLENCODED, defaultProfile());

            assertThat(result.payload()).contains("client_id=abc");
            assertThat(result.payload()).contains("client_secret=***");
            assertThat(result.payload()).contains("code=***");
            assertThat(result.payload()).doesNotContain("secret-value", "auth-code");
        }

        @Test
        @DisplayName("application/xml 应以 plain 模式输出")
        void applicationXml_shouldOutputAsPlain() {
            String xml = "<root><name>测试</name></root>";
            byte[] body = xml.getBytes(StandardCharsets.UTF_8);
            BodyLogResult result = BodyLogFormatter.format(body, MediaType.APPLICATION_XML, defaultProfile());

            assertThat(result.mode()).isEqualTo("plain");
            assertThat(result.payload()).isEqualTo(xml);
        }

        @Test
        @DisplayName("UTF-8 中文内容应正确解码")
        void utf8Chinese_shouldDecodeCorrectly() {
            String chinese = "你好，世界！这是一段中文测试内容。";
            byte[] body = chinese.getBytes(StandardCharsets.UTF_8);
            BodyLogResult result = BodyLogFormatter.format(body, MediaType.TEXT_PLAIN, defaultProfile());

            assertThat(result.payload()).isEqualTo(chinese);
        }

        @Test
        @DisplayName("指定 charset 的 MediaType 应使用对应编码解码")
        void mediaTypeWithCharset_shouldUseSpecifiedCharset() {
            String text = "测试内容";
            byte[] body = text.getBytes(StandardCharsets.UTF_8);
            MediaType mediaType = MediaType.parseMediaType("text/plain;charset=UTF-8");

            BodyLogResult result = BodyLogFormatter.format(body, mediaType, defaultProfile());

            assertThat(result.payload()).isEqualTo(text);
        }

    }

    @Nested
    @DisplayName("截断处理测试")
    class TruncationTest {

        @Test
        @DisplayName("Body 未超过最大长度时不截断")
        void bodyWithinLimit_shouldNotTruncate() {
            byte[] body = "Short content".getBytes(StandardCharsets.UTF_8);
            BodyLogResult result = BodyLogFormatter.format(body, MediaType.TEXT_PLAIN, profileWithMaxBody(100));

            assertThat(result.truncated()).isFalse();
            assertThat(result.payload()).isEqualTo("Short content");
        }

        @Test
        @DisplayName("Body 超过最大长度时应截断并标记")
        void bodyExceedsLimit_shouldTruncateAndMark() {
            // 创建超过限制的内容
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 100; i++) {
                sb.append("A");
            }
            byte[] body = sb.toString().getBytes(StandardCharsets.UTF_8);

            BodyLogResult result = BodyLogFormatter.format(body, MediaType.TEXT_PLAIN, profileWithMaxBody(50));

            assertThat(result.truncated()).isTrue();
            assertThat(result.length()).isEqualTo(100);
            assertThat(result.payload()).contains("[truncated");
            assertThat(result.payload()).contains("logged=50 bytes");
            assertThat(result.payload()).contains("total=100 bytes");
        }

        @Test
        @DisplayName("maxBody 为 0 时不截断")
        void maxBodyZero_shouldNotTruncate() {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 5000; i++) {
                sb.append("X");
            }
            byte[] body = sb.toString().getBytes(StandardCharsets.UTF_8);

            BodyLogResult result = BodyLogFormatter.format(body, MediaType.TEXT_PLAIN, profileWithMaxBody(0));

            assertThat(result.truncated()).isFalse();
            assertThat(result.payload()).hasSize(5000);
        }

        @Test
        @DisplayName("maxBody 为负数时不截断")
        void maxBodyNegative_shouldNotTruncate() {
            byte[] body = "Test content".getBytes(StandardCharsets.UTF_8);

            BodyLogResult result = BodyLogFormatter.format(body, MediaType.TEXT_PLAIN, profileWithMaxBody(-1));

            assertThat(result.truncated()).isFalse();
        }

    }

    @Nested
    @DisplayName("文本与二进制判断测试")
    class TextOrBinaryTest {

        @Test
        @DisplayName("文本类型以 plain 输出")
        void textType_shouldOutputAsPlain() {
            byte[] body = "Hello".getBytes(StandardCharsets.UTF_8);
            BodyLogResult result = BodyLogFormatter.format(body, MediaType.TEXT_PLAIN, defaultProfile());

            assertThat(result.mode()).isEqualTo("plain");
            assertThat(result.payload()).isEqualTo("Hello");
        }

        @Test
        @DisplayName("MediaType 为 null 时，文本内容以 plain 输出")
        void nullMediaTypeTextContent_shouldOutputAsPlain() {
            byte[] body = "This is plain text".getBytes(StandardCharsets.UTF_8);
            BodyLogResult result = BodyLogFormatter.format(body, null, defaultProfile());

            // 内容看起来像文本，应该以 plain 输出
            assertThat(result.mode()).isEqualTo("plain");
            assertThat(result.payload()).isEqualTo("This is plain text");
        }

        @Test
        @DisplayName("MediaType 为 null 时，二进制内容以 Base64 输出")
        void nullMediaTypeBinaryContent_shouldOutputAsBase64() {
            // 创建明显的二进制内容
            byte[] body = new byte[20];
            for (int i = 0; i < 20; i++) {
                body[i] = (byte) (i % 5); // 大量不可打印字符
            }
            BodyLogResult result = BodyLogFormatter.format(body, null, defaultProfile());

            assertThat(result.mode()).isEqualTo("base64");
        }

    }

    @Nested
    @DisplayName("Base64 编码测试")
    class Base64EncodingTest {

        @Test
        @DisplayName("二进制内容应正确编码为 Base64")
        void binaryContent_shouldEncodeToBase64Correctly() {
            byte[] body = new byte[]{0x00, 0x01, 0x02, 0x03, 0x04};
            BodyLogResult result = BodyLogFormatter.format(body, null, defaultProfile());

            String expected = Base64.getEncoder().encodeToString(body);
            assertThat(result.mode()).isEqualTo("base64");
            assertThat(result.payload()).isEqualTo(expected);
        }

        @Test
        @DisplayName("Base64 编码后截断应正确处理")
        void base64WithTruncation_shouldHandleCorrectly() {
            byte[] body = new byte[100];
            for (int i = 0; i < 100; i++) {
                body[i] = (byte) i;
            }

            RestClientProfile profile = RestClientProfile.builder()
                    .logMaxBody(50)
                    .build();

            BodyLogResult result = BodyLogFormatter.format(body, null, profile);

            assertThat(result.mode()).isEqualTo("base64");
            assertThat(result.truncated()).isTrue();
            assertThat(result.length()).isEqualTo(100);
            assertThat(result.payload()).contains("[truncated");
        }

    }

    @Nested
    @DisplayName("边界情况测试")
    class EdgeCaseTest {

        @Test
        @DisplayName("刚好等于最大长度的 Body 不应截断")
        void bodyExactlyAtLimit_shouldNotTruncate() {
            byte[] body = new byte[50];
            for (int i = 0; i < 50; i++) {
                body[i] = 'A';
            }

            BodyLogResult result = BodyLogFormatter.format(body, MediaType.TEXT_PLAIN, profileWithMaxBody(50));

            assertThat(result.truncated()).isFalse();
        }

        @Test
        @DisplayName("超过最大长度 1 字节应截断")
        void bodyOneByteOverLimit_shouldTruncate() {
            byte[] body = new byte[51];
            for (int i = 0; i < 51; i++) {
                body[i] = 'A';
            }

            BodyLogResult result = BodyLogFormatter.format(body, MediaType.TEXT_PLAIN, profileWithMaxBody(50));

            assertThat(result.truncated()).isTrue();
        }

        @Test
        @DisplayName("单字节 Body 应正确处理")
        void singleByte_shouldHandleCorrectly() {
            byte[] body = new byte[]{'A'};
            BodyLogResult result = BodyLogFormatter.format(body, MediaType.TEXT_PLAIN, defaultProfile());

            assertThat(result.length()).isEqualTo(1);
            assertThat(result.payload()).isEqualTo("A");
        }

    }

}