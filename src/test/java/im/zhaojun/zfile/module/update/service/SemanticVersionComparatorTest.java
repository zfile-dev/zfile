package im.zhaojun.zfile.module.update.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link SemanticVersionComparator} 单元测试.
 *
 * @author zhaojun
 */
@DisplayName("语义版本比较")
class SemanticVersionComparatorTest {

    @Test
    @DisplayName("补丁版本更高时返回正数")
    void compare_newerPatchVersion_returnsPositive() {
        assertTrue(SemanticVersionComparator.compare("5.0.1", "5.0.0") > 0);
    }

    @Test
    @DisplayName("缺失的尾部零不影响版本相等")
    void compare_missingTrailingZero_returnsEqual() {
        assertEquals(0, SemanticVersionComparator.compare("5.0", "5.0.0"));
    }

    @Test
    @DisplayName("正式版高于预发布版本")
    void compare_releaseAndPreRelease_releaseIsNewer() {
        assertTrue(SemanticVersionComparator.compare("5.0.0", "5.0.0-rc.1") > 0);
    }

    @Test
    @DisplayName("兼容 v 前缀、发行版后缀与构建信息")
    void compare_versionDecorations_ignoresDecorations() {
        assertEquals(0, SemanticVersionComparator.compare("v5.0.1+build.2", "5.0.1 Pro"));
    }

    @Test
    @DisplayName("版本格式非法时抛出异常")
    void compare_invalidVersion_throwsException() {
        assertThrows(IllegalArgumentException.class,
                () -> SemanticVersionComparator.compare("latest", "5.0.0"));
    }

    @ParameterizedTest
    @CsvSource({
            "5.10.0, 5.9.9, 1",
            "5.9.9, 5.10.0, -1",
            "6, 5.99.99, 1",
            "5.0.0.1, 5.0.0, 1",
            "5.0.0, 5.0.0.1, -1",
            "99999999999999999999.0, 99999999999999999998.0, 1",
            "5.0.0-rc.1, 5.0.0, -1",
            "5.0.0-rc.2, 5.0.0-rc.10, -1",
            "5.0.0-rc.1, 5.0.0-rc, 1",
            "5.0.0-rc, 5.0.0-rc.1, -1",
            "5.0.0-1, 5.0.0-alpha, -1",
            "5.0.0-alpha, 5.0.0-1, 1",
            "5.0.0-alpha, 5.0.0-beta, -1",
            "5.0.0-beta, 5.0.0-alpha, 1",
            "5.0.0-rc.1, 5.0.0-rc.1, 0",
            "5.0.1-rc.1, 5.0.0, 1",
            "V5.0.0, v5.0.0, 0",
            "'  5.0.0  ', 5.0.0, 0",
            "5.0.0-RC.1, 5.0.0-rc.1, 0",
            "5.0.0-alpha-1, 5.0.0-alpha-2, -1"
    })
    @DisplayName("按语义版本规则比较核心版本和预发布标识")
    void compare_orderingTable(String left, String right, int expectedSign) {
        assertEquals(expectedSign, Integer.signum(SemanticVersionComparator.compare(left, right)));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "v", "5..0", "5.a.0", ".5", "5.0.", "5.0.0-", "5.0.0-rc..1", "5.0.0-rc_1", "-1.0",
            "5.0.0-rc.1."})
    @DisplayName("空白、空段和非法字符的版本号被拒绝")
    void validate_rejectsMalformedVersions(String version) {
        assertThrows(IllegalArgumentException.class, () -> SemanticVersionComparator.validate(version));
    }

    @ParameterizedTest
    @ValueSource(strings = {"5", "5.0.0", "v5.0.0-rc.1+build.5", "5.0.0 Pro", "5.0.0-alpha-1"})
    @DisplayName("合法版本号通过校验")
    void validate_acceptsWellFormedVersions(String version) {
        assertDoesNotThrow(() -> SemanticVersionComparator.validate(version));
    }

    @Test
    @DisplayName("比较时右侧版本非法同样抛出异常")
    void compare_invalidRightVersion_throwsException() {
        assertThrows(IllegalArgumentException.class, () -> SemanticVersionComparator.compare("5.0.0", "x"));
    }

}