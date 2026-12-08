package im.zhaojun.zfile.core.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * LogSanitizer 日志脱敏工具测试。
 */
@DisplayName("LogSanitizer 日志脱敏工具测试")
class LogSanitizerTest {

    @Nested
    @DisplayName("脱敏测试")
    class SanitizeTest {

        @Test
        @DisplayName("JSON 中的敏感字段应被脱敏")
        void sanitize_jsonSensitiveFields() {
            String raw = "{\"access_token\":\"abc\",\"nested\":{\"refresh_token\":\"def\"},"
                    + "\"privateKey\":\"pk1\",\"private_key\":\"pk2\",\"passphrase\":\"raw-pass-value\","
                    + "\"loginTurnstileToken\":\"turnstile-token\",\"code\":200}";

            String result = LogSanitizer.sanitize(raw);

            assertThat(result).contains("\"access_token\":\"***\"");
            assertThat(result).contains("\"refresh_token\":\"***\"");
            assertThat(result).contains("\"privateKey\":\"***\"");
            assertThat(result).contains("\"private_key\":\"***\"");
            assertThat(result).contains("\"passphrase\":\"***\"");
            assertThat(result).contains("\"loginTurnstileToken\":\"***\"");
            assertThat(result).contains("\"code\":200");
            assertThat(result).doesNotContain(
                    "abc", "def", "pk1", "pk2", "raw-pass-value", "turnstile-token");
        }

        @Test
        @DisplayName("Query/Form 文本中的敏感字段应被脱敏")
        void sanitize_querySensitiveFields() {
            String raw = "client_id=a&client_secret=b&refresh_token=c&private_key=e&privateKey=f&passphrase=g&code=d";

            String result = LogSanitizer.sanitize(raw);

            assertThat(result).isEqualTo("client_id=a&client_secret=***&refresh_token=***"
                    + "&private_key=***&privateKey=***&passphrase=***&code=***");
        }

        @Test
        @DisplayName("驼峰密钥字段应被脱敏")
        void sanitize_camelCaseSecretFields() {
            String raw = "DogeCloudParam(accessKey=ak, secretAccessKey=sk, bucketName=bucket)";

            String result = LogSanitizer.sanitize(raw);

            assertThat(result).contains("accessKey=***");
            assertThat(result).contains("secretAccessKey=***");
            assertThat(result).contains("bucketName=bucket");
            assertThat(result).doesNotContain("ak", "sk");
        }

        @Test
        @DisplayName("敏感字段名对应的纯值应直接掩码")
        void sanitizeValue_sensitiveKeyShouldMaskRawValue() {
            String result = LogSanitizer.sanitizeValue("loginTurnstileSecretKey", "raw-secret-value");

            assertThat(result).isEqualTo("***");
        }

        @Test
        @DisplayName("审计值中的 token 时间类元数据不应被字段名误脱敏")
        void sanitizeAuditValue_tokenMetadataShouldKeepRawValue() {
            assertThat(LogSanitizer.sanitizeAuditValue("proxyTokenTime", "3600")).isEqualTo("3600");
            assertThat(LogSanitizer.sanitizeAuditValue("accessTokenExpireTime", "2026-05-05 12:00:00"))
                    .isEqualTo("2026-05-05 12:00:00");
            assertThat(LogSanitizer.sanitizeAuditValue("refreshTokenExpiresIn", "7200")).isEqualTo("7200");
            assertThat(LogSanitizer.sanitizeAuditValue("tokenExpireSeconds", "7200")).isEqualTo("7200");
        }

        @Test
        @DisplayName("审计值中的真实凭证字段仍应脱敏")
        void sanitizeAuditValue_sensitiveCredentialShouldMaskRawValue() {
            assertThat(LogSanitizer.sanitizeAuditValue("accessToken", "raw-token-value")).isEqualTo("***");
            assertThat(LogSanitizer.sanitizeAuditValue("secretAccessKey", "raw-secret-value")).isEqualTo("***");
            assertThat(LogSanitizer.sanitizeAuditValue("loginTurnstileSecretKey", "raw-secret-value")).isEqualTo("***");
            assertThat(LogSanitizer.sanitizeAuditValue("privateKey", "raw-private-key")).isEqualTo("***");
            assertThat(LogSanitizer.sanitizeAuditValue("passphrase", "raw-passphrase")).isEqualTo("***");
        }

        @Test
        @DisplayName("审计值中的普通字段内容仍应做文本脱敏")
        void sanitizeAuditValue_plainFieldShouldSanitizeTextValue() {
            String result = LogSanitizer.sanitizeAuditValue("remark", "callback token=raw-token&name=zfile");

            assertThat(result).isEqualTo("callback token=***&name=zfile");
            assertThat(result).doesNotContain("raw-token");
        }

        @Test
        @DisplayName("审计异常消息不应保留完整 URL 或 token")
        void sanitizeAuditMessage_shouldMaskUrlAndToken() {
            String raw = "上传失败: https://upload.example.com/path/file.txt?token=raw-token&Signature=secret";

            String result = LogSanitizer.sanitizeAuditMessage(raw);

            assertThat(result).contains("[URL]");
            assertThat(result).doesNotContain("https://upload.example.com", "raw-token", "Signature=secret");
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', textBlock = """
                Authorization: Bearer abc123 rejected|Authorization: *** rejected
                authorization=Basic dXNlcjpwYXNz failed|authorization=*** failed
                token: Bearer abc123, retry|token: ***, retry
                upstream said Bearer abc123 is invalid|upstream said Bearer *** is invalid
                error {"access_token":"abc123"} returned|error {"access_token":"***"} returned
                Bearer token expired|Bearer token expired
                """)
        @DisplayName("认证头中的 Bearer/Basic 凭据整体掩码，无键名的 Bearer 令牌只在含数字或符号时掩码，非 JSON 文本中带引号的键也脱敏")
        void sanitize_authorizationSchemeValues(String raw, String expected) {
            assertThat(LogSanitizer.sanitize(raw)).isEqualTo(expected);
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', textBlock = """
                GET https://h.example.com/p?token=abc&x=1 failed|GET https://h.example.com/p?*** failed
                see https://h.example.com/p and http://h2.example.com:8080/q?sig=z|see https://h.example.com/p and http://h2.example.com:8080/q?***
                password=hunter2 at https://h.example.com/?a=1|password=*** at https://h.example.com/?***
                """)
        @DisplayName("sanitizeUrlQuery 保留 URL 协议、主机和路径，只掩码 query，其余文本照常脱敏")
        void sanitizeUrlQuery_masksQueryOnly(String raw, String expected) {
            assertThat(LogSanitizer.sanitizeUrlQuery(raw)).isEqualTo(expected);
        }

        @ParameterizedTest
        @NullAndEmptySource
        @DisplayName("sanitizeUrlQuery 对 null 和空串原样返回")
        void sanitizeUrlQuery_nullOrEmpty(String value) {
            assertThat(LogSanitizer.sanitizeUrlQuery(value)).isEqualTo(value);
        }

        @Test
        @DisplayName("JSON 中的上传和下载 URL 字段应被脱敏")
        void sanitize_jsonUploadAndDownloadUrlShouldMask() {
            String raw = "{\"uploadUrl\":\"https://upload.example.com/token\",\"actualDownloadUrl\":\"https://download.example.com/file\"}";

            String result = LogSanitizer.sanitize(raw);

            assertThat(result).contains("\"uploadUrl\":\"***\"");
            assertThat(result).contains("\"actualDownloadUrl\":\"***\"");
            assertThat(result).doesNotContain("upload.example.com", "download.example.com");
        }

    }

    @Nested
    @DisplayName("摘要测试")
    class SummarizeTest {

        @Test
        @DisplayName("JSON 摘要不应包含原始敏感值")
        void summarize_jsonShouldHideSensitiveValue() {
            String raw = "{\"access_token\":\"abc\",\"expires_in\":7200,\"error\":\"invalid_grant\"}";

            String result = LogSanitizer.summarize(raw);

            assertThat(result).contains("access_token=***");
            assertThat(result).contains("expires_in=number");
            assertThat(result).contains("error=string(length=13)");
            assertThat(result).doesNotContain("abc", "invalid_grant");
        }

        @Test
        @DisplayName("非 JSON 摘要应截断并脱敏")
        void summarize_plainTextShouldMaskAndTruncate() {
            String raw = "access_token=abc " + "x".repeat(300);

            String result = LogSanitizer.summarize(raw);

            assertThat(result).contains("非 JSON 响应");
            assertThat(result).contains("access_token=***");
            assertThat(result).doesNotContain("abc");
            assertThat(result.length()).isLessThan(raw.length());
        }

    }

    @Nested
    @DisplayName("标识掩码测试")
    class MaskTokenTest {

        @ParameterizedTest(name = "[{index}] \"{0}\" -> {1}")
        @CsvSource(value = {
                "NIL, ***",
                "'', ***",
                "'          ', ***",
                "12345678, ***",
                "123456789, 1234***6789"
        }, nullValues = "NIL")
        @DisplayName("超过 8 个字符时保留首尾各 4 个字符，空白或不超过 8 个字符时整体掩码")
        void maskToken_keepsEdgesOnlyWhenLongerThanEightChars(String token, String expected) {
            assertThat(LogSanitizer.maskToken(token)).isEqualTo(expected);
        }

    }

}