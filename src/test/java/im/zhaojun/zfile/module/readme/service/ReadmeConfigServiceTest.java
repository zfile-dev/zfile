package im.zhaojun.zfile.module.readme.service;

import im.zhaojun.zfile.core.net.rest.testutil.TestHttpServer;
import im.zhaojun.zfile.core.exception.biz.InvalidStorageSourceBizException;
import im.zhaojun.zfile.module.readme.model.ResolvedReadme;
import im.zhaojun.zfile.module.readme.model.entity.ReadmeConfig;
import im.zhaojun.zfile.module.storage.event.StorageSourceCopyEvent;
import im.zhaojun.zfile.module.storage.event.StorageSourceDeleteEvent;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.readme.model.enums.ReadmeDisplayModeEnum;
import im.zhaojun.zfile.module.readme.model.enums.ReadmePathModeEnum;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageRuleMatchModeEnum;
import im.zhaojun.zfile.module.storage.service.StorageRuleMatchModeAssembler;
import im.zhaojun.zfile.module.storage.model.param.IStorageParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.testutil.StorageSourceContextTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link ReadmeConfigService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ReadmeConfigService 单元测试")
class ReadmeConfigServiceTest {

    @Mock
    private ReadmeConfigQueryService readmeConfigQueryService;

    @Mock
    private ReadmeConfigCommandService readmeConfigCommandService;

    @Mock
    private AbstractBaseFileService<IStorageParam> fileService;

    @InjectMocks
    private ReadmeConfigService readmeConfigService;

    private static final String STORAGE_KEY = "readme-test";

    private Integer registeredStorageId;

    @AfterEach
    void tearDown() {
        if (registeredStorageId != null) {
            StorageSourceContextTestSupport.unregister(STORAGE_KEY, registeredStorageId);
        }
    }

    @Nested
    @DisplayName("路径匹配")
    class PathMatchTest {

        @ParameterizedTest
        @CsvSource({
                "FOLDER_NAME_CONTAINS, docs, /docs",
                "FOLDER_NAME_CONTAINS, docs, /docs/sub",
                "FOLDER_AND_CHILDREN, /docs, /docs/sub",
                "FOLDER_AND_CHILDREN, /, /docs"
        })
        @DisplayName("自动规则在顶层目录和直接子目录显示文档")
        void findReadmeByPath_generatedRule_shouldReturnDocument(StorageRuleMatchModeEnum mode, String target, String path) {
            ReadmeConfig config = createReadmeConfig(null, ReadmePathModeEnum.RELATIVE);
            config.setMatchMode(mode);
            config.setMatchTarget(target);
            new StorageRuleMatchModeAssembler().fillForPersist(config);
            when(readmeConfigQueryService.findByStorageId(1)).thenReturn(List.of(config));

            assertSame(config, readmeConfigService.findReadmeByPath(1, path));
        }

        @Test
        @DisplayName("规则已过期时应返回 null")
        void findReadmeByPath_expiredRule_shouldReturnNull() {
            ReadmeConfig config = createReadmeConfig("/docs/**", ReadmePathModeEnum.RELATIVE);
            config.setEffectiveEndTime(new Date(System.currentTimeMillis() - 86_400_000L));
            when(readmeConfigQueryService.findByStorageId(1)).thenReturn(List.of(config));

            ReadmeConfig result = readmeConfigService.findReadmeByPath(1, "/docs/guide/");

            assertNull(result);
        }

        @Test
        @DisplayName("相对路径模式应返回命中的配置")
        void findReadmeByPath_relativeMode_shouldReturnMatchedConfig() {
            ReadmeConfig readmeConfig = createReadmeConfig("/docs/**", ReadmePathModeEnum.RELATIVE);
            when(readmeConfigQueryService.findByStorageId(1)).thenReturn(List.of(readmeConfig));

            ReadmeConfig result = readmeConfigService.findReadmeByPath(1, "/docs/guide/");

            assertSame(readmeConfig, result);
        }

        @Test
        @DisplayName("绝对路径模式应使用当前用户根路径匹配")
        void findReadmeByPath_absoluteMode_shouldUseCurrentUserBasePath() {
            registerDriveService(1, fileService);
            when(fileService.getCurrentUserBasePath()).thenReturn("/users/alice");
            ReadmeConfig readmeConfig = createReadmeConfig("/users/alice/docs/**", ReadmePathModeEnum.ABSOLUTE);
            when(readmeConfigQueryService.findByStorageId(1)).thenReturn(List.of(readmeConfig));

            ReadmeConfig result = readmeConfigService.findReadmeByPath(1, "/docs/");

            assertSame(readmeConfig, result);
        }

        @Test
        @DisplayName("没有任何规则时返回 null")
        void findReadmeByPath_noRules_shouldReturnNull() {
            when(readmeConfigQueryService.findByStorageId(1)).thenReturn(List.of());

            assertNull(readmeConfigService.findReadmeByPath(1, "/docs/"));
        }

        @Test
        @DisplayName("按列表顺序返回第一条命中的规则")
        void findReadmeByPath_multipleMatches_shouldReturnFirst() {
            ReadmeConfig first = createReadmeConfig("/docs/**", ReadmePathModeEnum.RELATIVE);
            ReadmeConfig second = createReadmeConfig("/**", ReadmePathModeEnum.RELATIVE);
            when(readmeConfigQueryService.findByStorageId(1)).thenReturn(List.of(first, second));

            assertSame(first, readmeConfigService.findReadmeByPath(1, "/docs/a/"));
            assertSame(second, readmeConfigService.findReadmeByPath(1, "/other/"));
        }

        @Test
        @DisplayName("表达式为空、尚未生效和已过期的规则被跳过，继续匹配后续规则")
        void findReadmeByPath_ineligibleRules_shouldBeSkipped() {
            ReadmeConfig blank = createReadmeConfig("", ReadmePathModeEnum.RELATIVE);
            ReadmeConfig notYet = createReadmeConfig("/docs/**", ReadmePathModeEnum.RELATIVE);
            notYet.setEffectiveStartTime(new Date(System.currentTimeMillis() + 86_400_000L));
            ReadmeConfig expired = createReadmeConfig("/docs/**", ReadmePathModeEnum.RELATIVE);
            expired.setEffectiveEndTime(new Date(System.currentTimeMillis() - 86_400_000L));
            ReadmeConfig effective = createReadmeConfig("/docs/**", ReadmePathModeEnum.RELATIVE);
            when(readmeConfigQueryService.findByStorageId(1))
                    .thenReturn(List.of(blank, notYet, expired, effective));

            assertSame(effective, readmeConfigService.findReadmeByPath(1, "/docs/a/"));
        }

        @Test
        @DisplayName("绝对路径规则无法取得存储源时抛出存储源无效异常，不跳过该规则")
        void findReadmeByPath_absoluteRuleWithoutStorage_shouldThrow() {
            ReadmeConfig absolute = createReadmeConfig("/users/alice/docs/**", ReadmePathModeEnum.ABSOLUTE);
            ReadmeConfig relative = createReadmeConfig("/docs/**", ReadmePathModeEnum.RELATIVE);
            when(readmeConfigQueryService.findByStorageId(404)).thenReturn(List.of(absolute, relative));

            assertThrows(InvalidStorageSourceBizException.class, () -> readmeConfigService.findReadmeByPath(404, "/docs/"));
        }

        @Test
        @DisplayName("已入库的规则表达式不合法时跳过该规则，继续匹配后续规则")
        void findReadmeByPath_invalidStoredExpression_shouldSkipRule() {
            ReadmeConfig invalid = createReadmeConfig("/docs/{", ReadmePathModeEnum.RELATIVE);
            ReadmeConfig valid = createReadmeConfig("/docs/**", ReadmePathModeEnum.RELATIVE);
            when(readmeConfigQueryService.findByStorageId(9)).thenReturn(List.of(invalid, valid));

            assertSame(valid, readmeConfigService.findReadmeByPath(9, "/docs/"));
        }

        @Test
        @DisplayName("绝对路径规则不匹配当前用户根路径下的目录时返回 null")
        void findReadmeByPath_absoluteMode_otherUserBasePathDoesNotMatch() {
            registerDriveService(1, fileService);
            when(fileService.getCurrentUserBasePath()).thenReturn("/users/bob");
            ReadmeConfig readmeConfig = createReadmeConfig("/users/alice/docs/**", ReadmePathModeEnum.ABSOLUTE);
            when(readmeConfigQueryService.findByStorageId(1)).thenReturn(List.of(readmeConfig));

            assertNull(readmeConfigService.findReadmeByPath(1, "/docs/"));
        }

    }

    @Nested
    @DisplayName("目录文档来源")
    class DirectoryReadmeTest {

        @ParameterizedTest
        @ValueSource(strings = {"readme.md", "README.md", "ReAdMe.Md"})
        @DisplayName("未命中规则时按实际文件名读取 README 并在底部展示")
        void readsDirectoryFile(String name) throws Exception {
            try (TestHttpServer server = new TestHttpServer()) {
                server.enqueue("/content", "# 测试目录文档");
                server.start();
                registerDriveService(1, fileService);
                when(readmeConfigQueryService.findByStorageId(1)).thenReturn(List.of(
                        createReadmeConfig("/other/**", ReadmePathModeEnum.RELATIVE)));
                when(fileService.fileList("/docs/")).thenReturn(List.of(
                        fileItem("readme.md", FileTypeEnum.FOLDER, null),
                        fileItem("README.md.bak", FileTypeEnum.FILE, null),
                        fileItem(name, FileTypeEnum.FILE, server.url("/content"))));

                ResolvedReadme result = readmeConfigService.getByStorageAndPath(1, "/docs/", true);

                assertEquals("# 测试目录文档", result.readmeText());
                assertEquals(ReadmeDisplayModeEnum.BOTTOM, result.readmeDisplayMode());
                assertEquals("/docs/" + name, result.readmeFilePath());
                assertNull(result.readmeConfigId());
            }
        }

        @Test
        @DisplayName("目录下没有 README 文件时返回空文档")
        void missingFile() throws Exception {
            registerDriveService(1, fileService);
            when(fileService.fileList("/docs/")).thenReturn(List.of());

            assertEmptyReadme(readmeConfigService.getByStorageAndPath(1, "/docs/", true));
        }

        @Test
        @DisplayName("下载 README 失败时返回空文档")
        void downloadFailure() throws Exception {
            try (TestHttpServer server = new TestHttpServer()) {
                server.enqueue("/content", 500, "下载失败", "text/plain");
                server.start();
                registerDriveService(1, fileService);
                when(fileService.fileList("/docs/")).thenReturn(List.of(
                        fileItem("readme.md", FileTypeEnum.FILE, server.url("/content"))));

                assertEmptyReadme(readmeConfigService.getByStorageAndPath(1, "/docs/", true));
            }
        }

        @Test
        @DisplayName("存储源不存在时返回空文档")
        void unknownStorage() {
            assertEmptyReadme(readmeConfigService.getByStorageAndPath(404, "/docs/", true));
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(booleans = {true, false})
        @DisplayName("命中目录文档规则时直接采用规则内容和展示位置")
        void matchedRuleTakesPrecedence(Boolean compatibility) {
            registerDriveService(1, fileService);
            ReadmeConfig rule = createReadmeConfig("/docs/**", ReadmePathModeEnum.RELATIVE);
            rule.setId(7);
            rule.setDisplayMode(ReadmeDisplayModeEnum.TOP);
            when(readmeConfigQueryService.findByStorageId(1)).thenReturn(List.of(rule));

            ResolvedReadme result = readmeConfigService.getByStorageAndPath(1, "/docs/a/", compatibility);

            assertEquals(7, result.readmeConfigId());
            assertEquals("测试内容", result.readmeText());
            assertEquals(ReadmeDisplayModeEnum.TOP, result.readmeDisplayMode());
            assertNull(result.readmeFilePath());
            verifyNoInteractions(fileService);
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(booleans = false)
        @DisplayName("关闭文件读取且没有匹配规则时直接返回空文档")
        void noRuleAndFileReadingDisabled(Boolean compatibility) {
            registerDriveService(1, fileService);

            assertEmptyReadme(readmeConfigService.getByStorageAndPath(1, "/docs/", compatibility));
            verifyNoInteractions(fileService);
        }

        private void assertEmptyReadme(ResolvedReadme result) {
            assertNull(result.readmeConfigId());
            assertNull(result.readmeText());
            assertNull(result.readmeFilePath());
            assertEquals(ReadmeDisplayModeEnum.BOTTOM, result.readmeDisplayMode());
        }

    }

    @Nested
    @DisplayName("存储源事件")
    class StorageSourceEventTest {

        @Test
        @DisplayName("存储源删除时删除其目录文档设置")
        void onStorageSourceDelete_deletesConfigs() {
            StorageSource storageSource = new StorageSource();
            storageSource.setId(7);
            storageSource.setName("s");
            storageSource.setType(StorageTypeEnum.LOCAL);
            when(readmeConfigCommandService.deleteByStorageId(7)).thenReturn(3);

            readmeConfigService.onStorageSourceDelete(new StorageSourceDeleteEvent(storageSource));

            verify(readmeConfigCommandService).deleteByStorageId(7);
        }

        @Test
        @DisplayName("存储源复制时把源存储源的设置复制到新存储源")
        void onStorageSourceCopy_copiesConfigs() {
            ReadmeConfig readmeConfig = createReadmeConfig("/docs/**", ReadmePathModeEnum.RELATIVE);
            when(readmeConfigQueryService.findByStorageId(1)).thenReturn(List.of(readmeConfig));

            readmeConfigService.onStorageSourceCopy(new StorageSourceCopyEvent(1, 2));

            verify(readmeConfigCommandService).copyToStorageId(2, List.of(readmeConfig));
        }

    }

    private ReadmeConfig createReadmeConfig(String expression, ReadmePathModeEnum pathMode) {
        ReadmeConfig readmeConfig = new ReadmeConfig();
        readmeConfig.setStorageId(1);
        readmeConfig.setExpression(expression);
        readmeConfig.setDescription("测试目录文档");
        readmeConfig.setReadmeText("测试内容");
        readmeConfig.setDisplayMode(ReadmeDisplayModeEnum.BOTTOM);
        readmeConfig.setPathMode(pathMode);
        return readmeConfig;
    }

    private static FileItemResult fileItem(String name, FileTypeEnum type, String url) {
        FileItemResult fileItemResult = new FileItemResult();
        fileItemResult.setName(name);
        fileItemResult.setType(type);
        fileItemResult.setUrl(url);
        return fileItemResult;
    }

    private void registerDriveService(Integer storageId, AbstractBaseFileService<?> fileService) {
        StorageSourceContextTestSupport.register(STORAGE_KEY, storageId, fileService);
        registeredStorageId = storageId;
    }

}