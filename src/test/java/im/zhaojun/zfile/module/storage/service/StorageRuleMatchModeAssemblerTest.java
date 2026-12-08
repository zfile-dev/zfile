package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.PatternMatcherUtils;
import im.zhaojun.zfile.module.filter.model.entity.FilterConfig;
import im.zhaojun.zfile.module.readme.model.entity.ReadmeConfig;
import im.zhaojun.zfile.module.storage.model.enums.StorageRuleMatchModeEnum;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link StorageRuleMatchModeAssembler} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("StorageRuleMatchModeAssembler 单元测试")
class StorageRuleMatchModeAssemblerTest {

    private final StorageRuleMatchModeAssembler storageRuleMatchModeAssembler = new StorageRuleMatchModeAssembler();

    @Nested
    @DisplayName("目录文档")
    class ReadmeTest {

        @Test
        @DisplayName("目录名称规则应匹配根目录下的目标目录及其子级")
        void fillForPersist_folderNameContains_shouldMatchTopLevelFolder() {
            ReadmeConfig readmeConfig = new ReadmeConfig();
            readmeConfig.setMatchMode(StorageRuleMatchModeEnum.FOLDER_NAME_CONTAINS);
            readmeConfig.setMatchTarget("docs");

            storageRuleMatchModeAssembler.fillForPersist(readmeConfig);

            assertEquals("/{,**/}*docs*/**", readmeConfig.getExpression());
            assertTrue(PatternMatcherUtils.testCompatibilityGlobPattern(readmeConfig.getExpression(), "/docs"));
            assertTrue(PatternMatcherUtils.testCompatibilityGlobPattern(readmeConfig.getExpression(), "/docs/guide"));
            assertTrue(PatternMatcherUtils.testCompatibilityGlobPattern(readmeConfig.getExpression(), "/project/docs"));
        }

        @Test
        @DisplayName("根目录模式应生成根目录表达式并保留元数据")
        void fillForPersist_rootOnly_shouldPersistMetadata() {
            ReadmeConfig readmeConfig = new ReadmeConfig();
            readmeConfig.setExpression("/old");
            readmeConfig.setMatchMode(StorageRuleMatchModeEnum.ROOT_ONLY);
            readmeConfig.setMatchTarget("/");

            storageRuleMatchModeAssembler.fillForPersist(readmeConfig);

            assertEquals("/", readmeConfig.getExpression());
            assertEquals(StorageRuleMatchModeEnum.ROOT_ONLY, readmeConfig.getMatchMode());
            assertEquals("/", readmeConfig.getMatchTarget());
        }

    }

    @Nested
    @DisplayName("文件过滤")
    class FilterTest {

        @Test
        @DisplayName("扩展名模式应生成文件过滤表达式并保留元数据")
        void fillForPersist_fileExtension_shouldPersistMetadata() {
            FilterConfig filterConfig = new FilterConfig();
            filterConfig.setExpression("/old");
            filterConfig.setMatchMode(StorageRuleMatchModeEnum.FILE_EXTENSION);
            filterConfig.setMatchTarget(".log");

            storageRuleMatchModeAssembler.fillForPersist(filterConfig);

            assertEquals("/{,**/}*.log", filterConfig.getExpression());
            assertEquals(StorageRuleMatchModeEnum.FILE_EXTENSION, filterConfig.getMatchMode());
            assertEquals("log", filterConfig.getMatchTarget());
        }


        @ParameterizedTest
        @CsvSource({
                "FOLDER_NAME_CONTAINS, Thumbs.db, /**/*Thumbs.db*/**, '/{,**/}*Thumbs.db*/**'",
                "FILE_EXTENSION, db, /**/*.db, '/{,**/}*.db'",
                "FILE_EXTENSION, db, **/*.db, '/{,**/}*.db'"
        })
        @DisplayName("保存已有自动规则时应生成包含根目录的表达式")
        void fillForPersist_existingGeneratedRule_shouldRebuildExpression(StorageRuleMatchModeEnum matchMode,
                                                                          String target,
                                                                          String expression,
                                                                          String expectedExpression) {
            FilterConfig filterConfig = new FilterConfig();
            filterConfig.setMatchMode(matchMode);
            filterConfig.setMatchTarget(target);
            filterConfig.setExpression(expression);

            storageRuleMatchModeAssembler.fillForPersist(filterConfig);

            assertEquals(expectedExpression, filterConfig.getExpression());
            assertEquals(matchMode, filterConfig.getMatchMode());
            assertEquals(target, filterConfig.getMatchTarget());
        }


        @ParameterizedTest
        @CsvSource({
                "'/{,**/}*Thumbs.db*/**', FOLDER_NAME_CONTAINS, Thumbs.db",
                "'/{,**/}*.db', FILE_EXTENSION, db",
                "/**/*Thumbs.db*/**, FOLDER_NAME_CONTAINS, Thumbs.db",
                "/**/*.db, FILE_EXTENSION, db",
                "**/*.db, FILE_EXTENSION, db"
        })
        @DisplayName("新旧自动表达式均应解析为对应模式且不改写原表达式")
        void fillLegacyMetadataOnly_generatedExpression_shouldFillMetadata(String expression,
                                                                           StorageRuleMatchModeEnum matchMode,
                                                                           String target) {
            FilterConfig filterConfig = new FilterConfig();
            filterConfig.setExpression(expression);

            storageRuleMatchModeAssembler.fillLegacyMetadataOnly(filterConfig);

            assertEquals(expression, filterConfig.getExpression());
            assertEquals(matchMode, filterConfig.getMatchMode());
            assertEquals(target, filterConfig.getMatchTarget());
        }


        @ParameterizedTest
        @ValueSource(strings = {"/**/*Thumbs.db*/**", "/**/*.db", "/{,**/}*.db"})
        @DisplayName("自定义 Glob 应原样保存")
        void fillForPersist_customGlob_shouldKeepExpression(String expression) {
            FilterConfig filterConfig = new FilterConfig();
            filterConfig.setMatchMode(StorageRuleMatchModeEnum.CUSTOM_GLOB);
            filterConfig.setExpression(expression);

            storageRuleMatchModeAssembler.fillForPersist(filterConfig);

            assertEquals(expression, filterConfig.getExpression());
            assertEquals(StorageRuleMatchModeEnum.CUSTOM_GLOB, filterConfig.getMatchMode());
        }


        @Test
        @DisplayName("文件过滤不支持根目录模式")
        void fillForPersist_rootOnly_shouldThrow() {
            FilterConfig filterConfig = new FilterConfig();
            filterConfig.setMatchMode(StorageRuleMatchModeEnum.ROOT_ONLY);
            filterConfig.setMatchTarget("/");

            assertThrows(BizException.class, () -> storageRuleMatchModeAssembler.fillForPersist(filterConfig));
        }


        @Test
        @DisplayName("旧扩展名表达式应回填扩展名模式")
        void fillLegacyMetadataOnly_fileExtension_shouldFillMetadata() {
            FilterConfig filterConfig = new FilterConfig();
            filterConfig.setExpression("/**/*.tmp");

            storageRuleMatchModeAssembler.fillLegacyMetadataOnly(filterConfig);

            assertEquals("/**/*.tmp", filterConfig.getExpression());
            assertEquals(StorageRuleMatchModeEnum.FILE_EXTENSION, filterConfig.getMatchMode());
            assertEquals("tmp", filterConfig.getMatchTarget());
        }

    }

}