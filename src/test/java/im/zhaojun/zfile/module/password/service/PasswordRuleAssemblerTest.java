package im.zhaojun.zfile.module.password.service;

import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.password.model.entity.PasswordConfig;
import im.zhaojun.zfile.module.password.model.enums.PasswordMatchModeEnum;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@link PasswordRuleAssembler} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("PasswordRuleAssembler 单元测试")
class PasswordRuleAssemblerTest {

    private final PasswordRuleAssembler passwordRuleAssembler = new PasswordRuleAssembler();

    @Nested
    @DisplayName("parseLegacy")
    class ParseLegacyTest {

        @ParameterizedTest(name = "[{index}] {0} -> {1} {2}")
        @CsvSource({
                "/, ROOT_ONLY, /",
                "/docs, FOLDER_ONLY, /docs",
                "/docs/, FOLDER_ONLY, /docs",
                "/docs/*, FOLDER_AND_CHILDREN, /docs",
                "/docs/**, FOLDER_AND_DESCENDANTS, /docs",
                "/docs/**/, FOLDER_AND_DESCENDANTS, /docs",
                "/**/*secret*/**, FOLDER_NAME_CONTAINS, secret",
                "*.png, CUSTOM_GLOB, *.png",
                "/doc?, CUSTOM_GLOB, /doc?",
                "'/{a,b}', CUSTOM_GLOB, '/{a,b}'",
                "/docs/[ab], CUSTOM_GLOB, /docs/[ab]",
                "/docs/**/secret, CUSTOM_GLOB, /docs/**/secret"
        })
        @DisplayName("历史表达式按形态解析为匹配模式与目标，无法识别的保留为自定义 Glob")
        void parseLegacy_shouldResolveModeAndTarget(String expression, PasswordMatchModeEnum expectedMode,
                                                    String expectedTarget) {
            PasswordRuleAssembler.PasswordRuleMetadata metadata = passwordRuleAssembler.parseLegacy(expression);

            assertEquals(expectedMode, metadata.matchMode());
            assertEquals(expectedTarget, metadata.matchTarget());
        }

    }

    @Nested
    @DisplayName("fillForPersist")
    class FillForPersistTest {

        @ParameterizedTest(name = "[{index}] {0} {1} {2} -> {3} {4}")
        @CsvSource(value = {
                "ROOT_ONLY, /docs, NIL, /, /",
                "FOLDER_ONLY, docs/, NIL, /docs, /docs",
                "FOLDER_AND_CHILDREN, /docs/, NIL, '/docs{,/*}', /docs",
                "FOLDER_AND_DESCENDANTS, /docs/, NIL, /docs/**, /docs",
                "FOLDER_NAME_CONTAINS, secret, NIL, '/{,**/}*secret*/**', secret",
                "CUSTOM_GLOB, NIL, /docs/**/secret, /docs/**/secret, /docs/**/secret",
                "FOLDER_AND_DESCENDANTS, /docs, /docs/**/, /docs/**/, /docs",
                "FOLDER_ONLY, /docs, docs, docs, /docs"
        }, nullValues = "NIL")
        @DisplayName("按匹配模式生成表达式并规范目标；已有等价历史表达式时保留其字节内容")
        void fillForPersist_shouldGenerateExpressionAndTarget(PasswordMatchModeEnum matchMode, String matchTarget,
                                                             String expression, String expectedExpression,
                                                             String expectedTarget) {
            PasswordConfig passwordConfig = createPasswordConfig(matchMode, matchTarget, expression);

            passwordRuleAssembler.fillForPersist(passwordConfig);

            assertEquals(expectedExpression, passwordConfig.getExpression());
            assertEquals(expectedTarget, passwordConfig.getMatchTarget());
        }

        @Test
        @DisplayName("文件夹名称关键字包含 Glob 字符时应抛出异常")
        void fillForPersist_folderNameContainsWithGlobToken_shouldThrowException() {
            PasswordConfig passwordConfig = createPasswordConfig(PasswordMatchModeEnum.FOLDER_NAME_CONTAINS, "sec*", null);

            assertThrows(BizException.class, () -> passwordRuleAssembler.fillForPersist(passwordConfig));
        }

    }

    private PasswordConfig createPasswordConfig(PasswordMatchModeEnum matchMode, String matchTarget, String expression) {
        PasswordConfig passwordConfig = new PasswordConfig();
        passwordConfig.setMatchMode(matchMode);
        passwordConfig.setMatchTarget(matchTarget);
        passwordConfig.setExpression(expression);
        return passwordConfig;
    }

}