package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@link UserStorageRootPathNormalizer} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("用户存储源授权根路径规范化")
class UserStorageRootPathNormalizerTest {

    private final UserStorageRootPathNormalizer normalizer = new UserStorageRootPathNormalizer();

    @Nested
    @DisplayName("模板保存校验")
    class TemplateTest {

        @Test
        @DisplayName("仅新用户模板可保存变量，其他用户只能保存固定路径")
        void normalizeForUser_templateScope() {
            assertEquals("/users/${userId}", normalizer.normalizeForUser(
                    "/users/${userId}", UserConstant.NEW_USER_TEMPLATE_ID, "new"));
            assertThrows(BizException.class, () -> normalizer.normalizeForUser(
                    "/users/${userId}", UserConstant.ANONYMOUS_ID, "guest"));
            assertThrows(BizException.class, () -> normalizer.normalizeForUser("/users/${userId}", 17, "alice"));
            assertEquals("/users/alice", normalizer.normalizeForUser("/users/alice", 17, "alice"));
        }

        @Test
        @DisplayName("保留全部支持变量和路径段拼接")
        void normalizeTemplate_supported() {
            String path = "/users/${userId}_${username}/${year}/${month}/${day}";
            assertEquals(path, normalizer.normalizeTemplate(path, "alice"));
        }

        @Test
        @DisplayName("拒绝未知变量和不完整嵌套语法")
        void normalizeTemplate_invalidSyntax() {
            for (String path : java.util.List.of("/${email}", "/${year", "/${}", "/${${year}}", "/${year()}", "/${username}/../admin")) {
                assertThrows(BizException.class, () -> normalizer.normalizeTemplate(path, "alice"), path);
            }
        }

        @Test
        @DisplayName("保存时拒绝用户名注入路径")
        void normalizeTemplate_unsafeUsername() {
            for (String username : java.util.List.of("../admin", "..", ".", "a/b", "a\\b", "%2f", "${year}", "a\n")) {
                assertThrows(BizException.class, () -> normalizer.normalizeTemplate("/${username}", username), username);
            }
            assertEquals("/static", normalizer.normalizeTemplate("/static", "a/b"));
        }

    }

    @Nested
    @DisplayName("规范化")
    class NormalizeTest {

        @Test
        @DisplayName("根路径保持不变")
        void normalize_rootPath_shouldKeepRoot() {
            assertEquals("/", normalizer.normalize("///"));
        }

        @Test
        @DisplayName("合并重复分隔符并移除尾分隔符")
        void normalize_duplicateSlashes_shouldCanonicalize() {
            assertEquals("/团队/文档", normalizer.normalize(" /团队//文档/// "));
        }

        @Test
        @DisplayName("目录名中的普通百分号允许保留")
        void normalize_plainPercent_shouldKeep() {
            assertEquals("/完成度100%", normalizer.normalize("/完成度100%"));
        }

    }

    @Nested
    @DisplayName("非法路径")
    class InvalidPathTest {

        @Test
        @DisplayName("不以 / 开头的相对路径应拒绝")
        void normalize_relativePath_shouldThrow() {
            assertInvalid("team");
        }

        @Test
        @DisplayName("父路径段应拒绝")
        void normalize_parentSegment_shouldThrow() {
            assertInvalid("/team/../admin");
        }

        @Test
        @DisplayName("当前路径段应拒绝")
        void normalize_currentSegment_shouldThrow() {
            assertInvalid("/team/./docs");
        }

        @Test
        @DisplayName("反斜杠应拒绝")
        void normalize_backslash_shouldThrow() {
            assertInvalid("/team\\docs");
        }

        @Test
        @DisplayName("URL 编码片段应拒绝")
        void normalize_encodedOctet_shouldThrow() {
            assertInvalid("/team/%2e%2e/admin");
        }

        private void assertInvalid(String path) {
            BizException exception = assertThrows(BizException.class, () -> normalizer.normalize(path));
            assertEquals(ErrorCode.BIZ_STORAGE_USER_PERMISSION_PARAM_INVALID.getCode(), exception.getCode());
        }

    }

}