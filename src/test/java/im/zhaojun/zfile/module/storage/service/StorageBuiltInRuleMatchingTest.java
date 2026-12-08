package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.util.PatternMatcherUtils;
import im.zhaojun.zfile.module.filter.model.entity.FilterConfig;
import im.zhaojun.zfile.module.password.model.entity.PasswordConfig;
import im.zhaojun.zfile.module.password.model.enums.PasswordMatchModeEnum;
import im.zhaojun.zfile.module.password.service.PasswordRuleAssembler;
import im.zhaojun.zfile.module.readme.model.entity.ReadmeConfig;
import im.zhaojun.zfile.module.storage.model.enums.StorageRuleMatchModeEnum;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("存储源内置规则匹配边界")
class StorageBuiltInRuleMatchingTest {

    private static final StorageRuleMatchModeAssembler STORAGE_ASSEMBLER = new StorageRuleMatchModeAssembler();

    private static final PasswordRuleAssembler PASSWORD_ASSEMBLER = new PasswordRuleAssembler();

    @Nested
    @DisplayName("内置模式")
    class BuiltInModes {

        @ParameterizedTest(name = "{0} {1} {2} -> {3}: {4}")
        @MethodSource("im.zhaojun.zfile.module.storage.service.StorageBuiltInRuleMatchingTest#matchingCases")
        @DisplayName("自动表达式应遵守目录层级和名称边界")
        void fillForPersist_shouldMatchExpectedPaths(String module, String mode, String target, String path, boolean expected) {
            String expression = assemble(module, mode, target, null);

            assertEquals(expected, PatternMatcherUtils.testCompatibilityGlobPattern(expression, path), expression);
        }

        @ParameterizedTest
        @MethodSource("im.zhaojun.zfile.module.storage.service.StorageBuiltInRuleMatchingTest#legacyCases")
        @DisplayName("保存旧模板后应生成新模板且元数据可往返解析")
        void fillForPersist_legacyTemplate_shouldRoundTrip(String module, String mode, String target,
                                                          String oldExpression, String expected) {
            String expression = assemble(module, mode, target, oldExpression);
            assertEquals(expected, expression);
            assertEquals(expected, assemble(module, mode, target, expression));

            if (module.equals("password")) {
                var metadata = PASSWORD_ASSEMBLER.parseLegacy(expression);
                assertEquals(mode, metadata.matchMode().name());
                assertEquals(target, metadata.matchTarget());
            } else {
                FilterConfig config = new FilterConfig();
                config.setExpression(expression);
                STORAGE_ASSEMBLER.fillLegacyMetadataOnly(config);
                assertEquals(mode, config.getMatchMode().name());
                assertEquals(target, config.getMatchTarget());
            }
            assertEquals(oldExpression, assemble(module, "CUSTOM_GLOB", oldExpression, oldExpression));
        }

    }

    private static Stream<Arguments> matchingCases() {
        List<RuleCase> cases = List.of(
                new RuleCase("ROOT_ONLY", "/", List.of("/"), List.of("/docs", "/docs/sub")),
                new RuleCase("FOLDER_ONLY", "/docs", List.of("/docs", "/docs/", "docs"),
                        List.of("/", "/docs/sub", "/docs/sub/deep", "/docs2")),
                new RuleCase("FOLDER_AND_CHILDREN", "/docs",
                        List.of("/docs", "/docs/", "/docs/sub", "/docs/sub/", "/docs/file.txt"),
                        List.of("/", "/docs/sub/deep", "/docs2")),
                new RuleCase("FOLDER_AND_CHILDREN", "/", List.of("/", "/docs", "/docs/", "/file.txt"),
                        List.of("/docs/sub", "/docs/sub/deep")),
                new RuleCase("FOLDER_AND_DESCENDANTS", "/docs",
                        List.of("/docs", "/docs/", "/docs/sub", "/docs/sub/deep", "/docs/file.txt"),
                        List.of("/", "/docs2")),
                new RuleCase("FOLDER_AND_DESCENDANTS", "/",
                        List.of("/", "/docs", "/docs/sub", "/docs/sub/deep"), List.of()),
                new RuleCase("FOLDER_NAME_CONTAINS", "secret",
                        List.of("/secret", "/secret/sub", "/some-secret-x", "/a/secret", "/a/secret/sub", "/secret-x/a/b"),
                        List.of("/", "/public", "/a/public")),
                new RuleCase("FILE_EXTENSION", "db", List.of("/Thumbs.db", "/a/Thumbs.db", "/a/b/Thumbs.db"),
                        List.of("/Thumbs.dbx", "/Thumbs.db.old", "/folder.db/file.txt")));
        return Stream.of("filter", "readme", "password").flatMap(module -> cases.stream()
                .filter(row -> !(module.equals("filter") && row.mode().equals("ROOT_ONLY")))
                .filter(row -> module.equals("filter") || !row.mode().equals("FILE_EXTENSION"))
                .flatMap(row -> Stream.of(true, false).flatMap(expected ->
                        (expected ? row.matches() : row.misses()).stream()
                                .map(path -> Arguments.of(module, row.mode(), row.target(), path, expected)))));
    }

    private static Stream<Arguments> legacyCases() {
        return Stream.of("filter", "readme", "password").flatMap(module -> Stream.of(
                Arguments.of(module, "FOLDER_AND_CHILDREN", "/docs", "/docs/*", "/docs{,/*}"),
                Arguments.of(module, "FOLDER_AND_CHILDREN", "/", "/*", "/{,*}"),
                Arguments.of(module, "FOLDER_NAME_CONTAINS", "secret", "/**/*secret*/**", "/{,**/}*secret*/**")));
    }

    private static String assemble(String module, String mode, String target, String expression) {
        if (module.equals("password")) {
            PasswordConfig config = new PasswordConfig();
            config.setMatchMode(PasswordMatchModeEnum.valueOf(mode));
            config.setMatchTarget(target);
            config.setExpression(expression);
            PASSWORD_ASSEMBLER.fillForPersist(config);
            return config.getExpression();
        }
        if (module.equals("readme")) {
            ReadmeConfig config = new ReadmeConfig();
            config.setMatchMode(StorageRuleMatchModeEnum.valueOf(mode));
            config.setMatchTarget(target);
            config.setExpression(expression);
            STORAGE_ASSEMBLER.fillForPersist(config);
            return config.getExpression();
        }
        FilterConfig config = new FilterConfig();
        config.setMatchMode(StorageRuleMatchModeEnum.valueOf(mode));
        config.setMatchTarget(target);
        config.setExpression(expression);
        STORAGE_ASSEMBLER.fillForPersist(config);
        return config.getExpression();
    }

    private record RuleCase(String mode, String target, List<String> matches, List<String> misses) {
    }

}