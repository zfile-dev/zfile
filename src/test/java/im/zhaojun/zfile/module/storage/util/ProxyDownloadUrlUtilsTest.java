package im.zhaojun.zfile.module.storage.util;

import im.zhaojun.zfile.module.storage.model.bo.ProxyDownloadSignaturePayload;
import im.zhaojun.zfile.module.storage.testutil.SignatureKeyTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Clock;
import java.time.Duration;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ProxyDownloadUrlUtils 工具类单元测试
 *
 * @author zhaojun
 */
@DisplayName("ProxyDownloadUrlUtils 工具类单元测试")
class ProxyDownloadUrlUtilsTest {

    private final SignatureKeyTestSupport.Restore signatureKey =
            SignatureKeyTestSupport.use(SignatureKeyTestSupport.fixedKeyConfigService());

    @AfterEach
    void tearDown() {
        ProxyDownloadUrlUtils.setClock(Clock.systemUTC());
        signatureKey.close();
    }

    @ParameterizedTest(name = "storageId={0}, path={1}")
    @MethodSource("roundTripPaths")
    @DisplayName("各类路径 - 签名生成后可校验通过")
    void roundTrip_pathVariants_signatureValid(Integer storageId, String pathAndName) {
        String signature = ProxyDownloadUrlUtils.generatorSignature(storageId, pathAndName, 1800, null, true, null);

        assertNotNull(signature);
        assertNotNull(ProxyDownloadUrlUtils.parseAndValidate(storageId, pathAndName, signature));
    }

    static Stream<Arguments> roundTripPaths() {
        return Stream.of(
                Arguments.of(1, "/folder/file.txt"),
                Arguments.of(100, "/a/b/c/d/e/file.txt"),
                Arguments.of(1, "/文档/报告.docx"),
                Arguments.of(1, "/folder/2024:01:01.txt"),
                Arguments.of(5, "/backup/2024:01:01:12:30:00-backup.tar.gz"),
                Arguments.of(1, "/folder:a/subfolder:b/file:c.txt"),
                Arguments.of(1, "/logs/app-2024-01-01T12:30:45.log"),
                Arguments.of(1, "/folder/:::"),
                Arguments.of(1, "/file.txt"),
                Arguments.of(999999, "/folder/file.txt"),
                Arguments.of(1, ""),
                Arguments.of(1, "/"),
                Arguments.of(1, "/folder/file@#$%^&*()_+.txt"));
    }

    @Nested
    @DisplayName("签名校验 - 失败场景")
    class ValidationFailureTest {

        @Test
        @DisplayName("存储源 ID 不匹配")
        void storageIdMismatch() {
            Integer storageId = 1;
            String pathAndName = "/folder/file.txt";
            Integer effectiveSecond = 1800;

            String signature = ProxyDownloadUrlUtils.generatorSignature(storageId, pathAndName, effectiveSecond, null, true, null);

            // 使用不同的存储源 ID 校验
            boolean valid = ProxyDownloadUrlUtils.parseAndValidate(2, pathAndName, signature) != null;
            assertFalse(valid, "存储源 ID 不匹配时签名应该无效");
        }

        @Test
        @DisplayName("文件路径不匹配")
        void pathMismatch() {
            Integer storageId = 1;
            String pathAndName = "/folder/file.txt";
            Integer effectiveSecond = 1800;

            String signature = ProxyDownloadUrlUtils.generatorSignature(storageId, pathAndName, effectiveSecond, null, true, null);

            // 使用不同的路径校验
            boolean valid = ProxyDownloadUrlUtils.parseAndValidate(storageId, "/folder/other.txt", signature) != null;
            assertFalse(valid, "文件路径不匹配时签名应该无效");
        }

        @Test
        @DisplayName("无效的签名字符串")
        void invalidSignature() {
            Integer storageId = 1;
            String pathAndName = "/folder/file.txt";
            String invalidSignature = "invalid_signature_string";

            boolean valid = ProxyDownloadUrlUtils.parseAndValidate(storageId, pathAndName, invalidSignature) != null;
            assertFalse(valid, "无效的签名字符串应该返回 false");
        }

        @Test
        @DisplayName("签名应携带限速快照")
        void parseAndValidate_shouldReturnLimitSnapshot() {
            Integer storageId = 1;
            String pathAndName = "/folder/file.txt";

            String signature = ProxyDownloadUrlUtils.generatorSignature(storageId, pathAndName, 1800, 10, true, null);
            ProxyDownloadSignaturePayload payload =
                    ProxyDownloadUrlUtils.parseAndValidate(storageId, pathAndName, signature);

            assertNotNull(payload);
            assertEquals(10, payload.getEffectiveProxyLimitSpeed());
            assertEquals(4, payload.getVersion());
            assertTrue(payload.getExpireRequired());
        }

        @Test
        @DisplayName("永久签名应不校验过期时间")
        void permanentSignature_shouldNotExpire() {
            Integer storageId = 1;
            String pathAndName = "/folder/file.txt";

            String signature = ProxyDownloadUrlUtils.generatorPermanentSignature(storageId, pathAndName, 0, null);
            ProxyDownloadUrlUtils.setClock(Clock.offset(Clock.systemUTC(), Duration.ofDays(365)));

            ProxyDownloadSignaturePayload payload =
                    ProxyDownloadUrlUtils.parseAndValidate(storageId, pathAndName, signature);

            assertNotNull(payload);
            assertEquals(4, payload.getVersion());
            assertFalse(payload.getExpireRequired());
            assertNull(payload.getExpireAt());
        }

        @Test
        @DisplayName("永久签名路径不匹配时应校验失败")
        void permanentSignature_pathMismatch_shouldFail() {
            Integer storageId = 1;
            String pathAndName = "/tenant-a/file.txt";

            String signature = ProxyDownloadUrlUtils.generatorPermanentSignature(storageId, pathAndName, 0, null);

            assertFalse((ProxyDownloadUrlUtils.parseAndValidate(storageId, "/tenant-b/file.txt", signature) != null));
        }

        @Test
        @DisplayName("签名应携带规则用户")
        void userBoundSignature_shouldReturnRuleUserId() {
            Integer storageId = 1;
            String pathAndName = "/folder/file.txt";

            String signature = ProxyDownloadUrlUtils.generatorPermanentSignature(
                    storageId, pathAndName, 0, 7);
            ProxyDownloadSignaturePayload payload =
                    ProxyDownloadUrlUtils.parseAndValidate(storageId, pathAndName, signature);

            assertNotNull(payload);
            assertEquals(7, payload.getUserId());
            assertEquals(4, payload.getVersion());
        }

    }

    @ParameterizedTest(name = "effectiveSecond={0}")
    @NullSource
    @ValueSource(ints = {0, 3600})
    @DisplayName("有效期取值 - 签名生成后可校验通过")
    void effectiveTime_signatureValid(Integer effectiveSecond) {
        String pathAndName = "/folder/file.txt";

        String signature = ProxyDownloadUrlUtils.generatorSignature(1, pathAndName, effectiveSecond, null, true, null);

        assertNotNull(ProxyDownloadUrlUtils.parseAndValidate(1, pathAndName, signature));
    }

    @ParameterizedTest(name = "configured={0}")
    @CsvSource(value = {"NULL, 1800", "-5, 1800", "0, 1800", "1, 1", "60, 60"}, nullValues = "NULL")
    @DisplayName("下载签名有效期未配置或小于 1 秒时为 1800 秒，否则取配置值")
    void resolveSignatureSeconds(Integer configuredSeconds, int expected) {
        assertEquals(expected, ProxyDownloadUrlUtils.resolveSignatureSeconds(configuredSeconds));
    }

    @ParameterizedTest(name = "elapsedMillis={0}")
    @CsvSource({"9000, true", "10001, false", "15000, false"})
    @DisplayName("有效期 10 秒的签名在到期前可校验通过，超过到期时间后校验失败")
    void expiration_signatureValidOnlyBeforeExpireAt(long elapsedMillis, boolean expectedValid) {
        String pathAndName = "/folder/file.txt";
        String signature = ProxyDownloadUrlUtils.generatorSignature(1, pathAndName, 10, null, true, null);
        ProxyDownloadUrlUtils.setClock(Clock.offset(Clock.systemUTC(), Duration.ofMillis(elapsedMillis)));

        assertEquals(expectedValid, ProxyDownloadUrlUtils.parseAndValidate(1, pathAndName, signature) != null);
    }

}