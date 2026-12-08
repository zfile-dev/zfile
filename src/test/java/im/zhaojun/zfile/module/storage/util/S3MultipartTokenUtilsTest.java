package im.zhaojun.zfile.module.storage.util;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.storage.model.bo.S3MultipartTokenPayload;
import im.zhaojun.zfile.module.storage.testutil.SignatureKeyTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("S3 分片上传 Token 工具")
class S3MultipartTokenUtilsTest {

    private final SignatureKeyTestSupport.Restore signatureKey =
            SignatureKeyTestSupport.use(SignatureKeyTestSupport.fixedKeyConfigService());

    @AfterEach
    void tearDown() {
        signatureKey.close();
    }

    @Nested
    @DisplayName("generateToken / parseAndValidate")
    class TokenTest {

        @Test
        @DisplayName("生成的 token 可解析出原始会话字段")
        void generateToken_validPayload_shouldParse() {
            String token = S3MultipartTokenUtils.generateToken(1, "bucket", "docs/a.txt", "upload-1", 5242880L, 60, false);

            S3MultipartTokenPayload payload = S3MultipartTokenUtils.parseAndValidate(token);

            assertEquals(1, payload.getStorageId());
            assertEquals("bucket", payload.getBucket());
            assertEquals("docs/a.txt", payload.getKey());
            assertEquals("upload-1", payload.getUploadId());
            assertEquals(5242880L, payload.getPartSize());
            assertNotNull(payload.getExpireAt());
            assertTrue(payload.getExpireAt() > System.currentTimeMillis());
            assertEquals(Boolean.FALSE, payload.getFailIfExists(), "6 参重载默认 failIfExists 为 false");
        }

        @Test
        @DisplayName("基础字段缺失时按会话失效处理")
        void parseAndValidate_missingRequiredField_shouldExpired() {
            String token = S3MultipartTokenUtils.generateToken(null, "bucket", "docs/a.txt", "upload-1", 1L, 60, false);

            BizException exception = assertThrows(BizException.class, () -> S3MultipartTokenUtils.parseAndValidate(token));

            assertEquals(ErrorCode.BIZ_UPLOAD_SESSION_EXPIRED.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("非法 token 解析为上传会话失效")
        void parseAndValidate_invalidToken_shouldThrowBizException() {
            BizException exception = assertThrows(BizException.class,
                    () -> S3MultipartTokenUtils.parseAndValidate("not-a-hex-token"));

            assertEquals("上传会话已失效，请重新上传", exception.getMessage());
        }

        @Test
        @DisplayName("failIfExists 应随 token 往返传递")
        void generateToken_failIfExists_shouldRoundTrip() {
            String token = S3MultipartTokenUtils.generateToken(1, "bucket", "docs/a.txt", "upload-1", 5242880L, 60, true);

            S3MultipartTokenPayload payload = S3MultipartTokenUtils.parseAndValidate(token);

            assertTrue(payload.getFailIfExists());
        }

    }

}