package im.zhaojun.zfile.module.share.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.biz.FilePathSecurityBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@link ShareEntryScopeValidator} 单元测试.
 *
 * @author zhaojun
 */
@DisplayName("分享条目访问范围校验")
class ShareEntryScopeValidatorTest {

    private final ShareEntryScopeValidator validator = new ShareEntryScopeValidator();

    @Nested
    @DisplayName("validatePath")
    class ValidatePathTest {

        @ParameterizedTest(name = "{1}")
        @CsvSource(delimiter = '|', value = {
                "[{\"name\":\"public.txt\",\"type\":\"FILE\"}]|/public.txt",
                "[{\"name\":\"docs\",\"type\":\"FOLDER\"}]|/docs/sub/a.txt"
        })
        @DisplayName("直接分享的文件和分享文件夹下的后代路径允许访问")
        void validatePath_sharedScope_shouldAllow(String shareItem, String path) {
            assertDoesNotThrow(() -> validator.validatePath(shareItem, path));
        }

        @ParameterizedTest(name = "{2}")
        @CsvSource(delimiter = '|', value = {
                "[{\"name\":\"public.txt\",\"type\":\"FILE\"}]|/private.txt|未分享的同目录文件",
                "[{\"name\":\"public.txt\",\"type\":\"FILE\"}]|/public.txt/secret.txt|直接分享的文件作为目录访问",
                "not-json|/public.txt|非法分享配置",
                "[{\"name\":\"public.txt\"}]|/public.txt|缺少类型的分享条目"
        })
        @DisplayName("访问范围外的路径或分享条目无法解析时拒绝访问")
        void validatePath_outsideScopeOrMalformed_shouldReject(String shareItem, String path, String scenario) {
            BizException exception = assertThrows(BizException.class, () -> validator.validatePath(shareItem, path));

            assertEquals(ErrorCode.BIZ_FILE_NOT_EXIST.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("父目录穿越路径应拒绝")
        void validatePath_parentTraversal_shouldThrow() {
            assertThrows(FilePathSecurityBizException.class, () -> validator.validatePath(
                    "[{\"name\":\"docs\",\"type\":\"FOLDER\"}]", "/docs/../private.txt"));
        }

    }

    @Nested
    @DisplayName("validateFolderPath")
    class ValidateFolderPathTest {

        private static final String SHARE_ITEM =
                "[{\"name\":\"docs\",\"type\":\"FOLDER\"},{\"name\":\"b.txt\",\"type\":\"FILE\"}]";

        @ParameterizedTest
        @ValueSource(strings = {"/docs", "/docs/", "/docs/sub"})
        @DisplayName("分享文件夹及其子目录允许浏览")
        void validateFolderPath_sharedFolder_shouldAllow(String path) {
            assertDoesNotThrow(() -> validator.validateFolderPath(SHARE_ITEM, path));
        }

        @ParameterizedTest
        @ValueSource(strings = {"/photos", "/photos/sub", "/b.txt", "/docs2"})
        @DisplayName("未分享的同级目录、分享的文件和同前缀目录拒绝浏览")
        void validateFolderPath_outsideSharedFolder_shouldReject(String path) {
            BizException exception = assertThrows(BizException.class,
                    () -> validator.validateFolderPath(SHARE_ITEM, path));

            assertEquals(ErrorCode.BIZ_FILE_NOT_EXIST.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("历史整目录分享不限制浏览路径")
        void validateFolderPath_legacyWholeDirectory_shouldAllow() {
            assertDoesNotThrow(() -> validator.validateFolderPath(null, "/photos"));
        }

    }

}