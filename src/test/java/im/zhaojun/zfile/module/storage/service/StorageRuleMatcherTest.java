package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.readme.model.entity.ReadmeConfig;
import im.zhaojun.zfile.module.readme.model.enums.ReadmePathModeEnum;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link StorageRuleMatcher} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("StorageRuleMatcher 单元测试")
class StorageRuleMatcherTest {

    @Test
    @DisplayName("按时间点返回命中规则下标，未生效、空表达式和 null 规则不计入")
    void matchedIndexes_shouldRespectTimeAndSkipIneligibleRules() {
        ReadmeConfig always = rule("/{,**/}*.log");
        ReadmeConfig empty = rule("");
        ReadmeConfig scheduled = rule("/logs/**");
        scheduled.setEffectiveStartTime(new Date(2_000_000_000_000L));
        List<ReadmeConfig> rules = Arrays.asList(always, empty, null, scheduled);

        assertEquals(List.of(0), StorageRuleMatcher.matchedIndexes(rules, "/logs/a.log", new Date(1_000_000_000_000L), "规则"));
        assertEquals(List.of(0, 3), StorageRuleMatcher.matchedIndexes(rules, "/logs/a.log", new Date(2_000_000_000_001L), "规则"));
    }

    @Test
    @DisplayName("按各规则对应的路径匹配并返回第一条命中的下标，没有命中时返回 -1")
    void firstMatchIndex_shouldUsePathOfEachRule() {
        ReadmeConfig absolute = rule("/users/alice/docs");
        absolute.setPathMode(ReadmePathModeEnum.ABSOLUTE);
        ReadmeConfig relative = rule("/docs");
        List<ReadmeConfig> rules = List.of(absolute, relative);

        assertEquals(0, StorageRuleMatcher.firstMatchIndex(rules,
                r -> r.getPathMode() == ReadmePathModeEnum.ABSOLUTE ? "/users/alice/docs" : "/docs", new Date(), "规则"));
        assertEquals(1, StorageRuleMatcher.firstMatchIndex(rules,
                r -> r.getPathMode() == ReadmePathModeEnum.ABSOLUTE ? "/users/bob/docs" : "/docs", new Date(), "规则"));
        assertEquals(-1, StorageRuleMatcher.firstMatchIndex(rules, r -> "/other", new Date(), "规则"));
    }

    @Test
    @DisplayName("表达式无法匹配时抛出系统错误，消息包含规则名称和表达式，不跳过该规则")
    void firstMatchIndex_invalidExpression_shouldThrow() {
        List<ReadmeConfig> rules = List.of(rule("/logs/{"), rule("/logs/**"));

        BizException exception = assertThrows(BizException.class,
                () -> StorageRuleMatcher.firstMatchIndex(rules, r -> "/logs/a.log", new Date(), "存储源 3 的目录文档规则"));

        assertEquals(ErrorCode.SYSTEM_ERROR.getCode(), exception.getCode());
        assertTrue(exception.getMessage().startsWith("存储源 3 的目录文档规则表达式 /logs/{"), exception.getMessage());
    }

    private static ReadmeConfig rule(String expression) {
        ReadmeConfig rule = new ReadmeConfig();
        rule.setExpression(expression);
        rule.setPathMode(ReadmePathModeEnum.RELATIVE);
        return rule;
    }

}