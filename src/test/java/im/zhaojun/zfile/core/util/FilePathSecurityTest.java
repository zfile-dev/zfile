package im.zhaojun.zfile.core.util;

import im.zhaojun.zfile.core.exception.biz.FilePathSecurityBizException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("文件路径穿越校验")
class FilePathSecurityTest {

    @Nested
    @DisplayName("路径段")
    class PathSegments {

        @ParameterizedTest
        @ValueSource(strings = {"..", ".", "/../secret.txt", "/docs/../../secret.txt", "/docs/..", "/./allowed.txt",
                "\\..\\secret.txt", "/docs\\..\\../secret.txt", "/%2e%2E/secret.txt", "/.%2e%2fsecret.txt",
                "/%252e%252e/secret.txt", "/%2e%2e%5csecret.txt", "/%252%65%252e/secret.txt"})
        @DisplayName("拒绝普通、编码及混合分隔符的目录跳转")
        void checkPathSecurity_relativeSegment_rejects(String path) {
            assertThrows(FilePathSecurityBizException.class, () -> FileUtils.checkPathSecurity(path));
        }

        @ParameterizedTest
        @ValueSource(strings = {"/", "/allowed.txt", "/docs/a..b.txt", "/.../file.txt", "/.hidden",
                "/中文/文件.txt", "/100%/a+b.txt", "/%20/file.txt", "/abc%zz.txt"})
        @DisplayName("保留普通文件名、隐藏文件和字面百分号")
        void checkPathSecurity_normalPath_accepts(String path) {
            assertDoesNotThrow(() -> FileUtils.checkPathSecurity(path));
        }

        @ParameterizedTest
        @ValueSource(strings = {".. ", ".. .", "... ", "/docs/.. /secret.txt", ".. \\.. \\secret.txt",
                "..%20", "/docs/..%20/secret.txt", "..%2e%20", "%2e%2e%20", "..%2520", "%252e%252e%2520"})
        @DisplayName("拒绝 Windows 尾随空格/点规范化后等价于上级目录的段")
        void checkPathSecurity_windowsTrailingNormalizedSegment_rejects(String path) {
            assertThrows(FilePathSecurityBizException.class, () -> FileUtils.checkPathSecurity(path));
        }

        @ParameterizedTest
        @ValueSource(strings = {"/report .txt", "/docs/. ./file.txt", "/a;b.txt", "/docs/..x/file.txt",
                "/docs/x../file.txt"})
        @DisplayName("保留尾随无空格的纯点段与含尾随点、分号的普通文件名")
        void checkPathSecurity_trailingDotsWithoutSpace_accepts(String path) {
            assertDoesNotThrow(() -> FileUtils.checkPathSecurity(path));
        }

    }

    @Nested
    @DisplayName("文件名")
    class Names {

        @ParameterizedTest
        @ValueSource(strings = {".", "..", "%2e%2e", "../secret.txt", "..\\secret.txt"})
        @DisplayName("文件名不能充当目录跳转")
        void checkNameSecurity_relativeSegment_rejects(String name) {
            assertThrows(FilePathSecurityBizException.class, () -> FileUtils.checkNameSecurity(name));
        }

    }

}