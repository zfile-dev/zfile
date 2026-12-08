package im.zhaojun.zfile.module.filter.service;

import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.filter.model.entity.FilterConfig;
import im.zhaojun.zfile.module.filter.model.enums.FilterConfigHiddenModeEnum;
import im.zhaojun.zfile.module.storage.event.StorageSourceCopyEvent;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageRuleMatchModeEnum;
import im.zhaojun.zfile.module.storage.service.StorageRuleMatchModeAssembler;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link FilterConfigService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("FilterConfigService 单元测试")
class FilterConfigServiceTest {

    @Mock
    private FilterConfigQueryService filterConfigQueryService;

    @Mock
    private FilterConfigCommandService filterConfigCommandService;

    @Mock
    private UserStorageSourceService userStorageSourceService;

    @InjectMocks
    private FilterConfigService filterConfigService;

    @Nested
    @DisplayName("规则判断")
    class RuleCheckTest {

        @ParameterizedTest
        @CsvSource({
                "FOLDER_NAME_CONTAINS, Thumbs.db",
                "FILE_EXTENSION, db"
        })
        @DisplayName("自动生成的名称和扩展名规则应隐藏根目录及各级子目录文件")
        void checkFileIsHidden_generatedRule_shouldMatchEveryDepth(StorageRuleMatchModeEnum matchMode, String target) {
            FilterConfig config = createFilterConfig(null, FilterConfigHiddenModeEnum.HIDDEN);
            config.setMatchMode(matchMode);
            config.setMatchTarget(target);
            new StorageRuleMatchModeAssembler().fillForPersist(config);
            when(filterConfigQueryService.findByStorageId(1)).thenReturn(List.of(config));

            for (String parent : List.of("/", "/photos/", "/photos/旅行/")) {
                assertTrue(filterConfigService.checkFileIsHidden(1, parent + "Thumbs.db"), parent);
                assertFalse(filterConfigService.checkFileIsHidden(1, parent + "photo.jpg"), parent);
                assertFalse(filterConfigService.checkFileIsHidden(1, parent + "ThumbsXdb"), parent);
            }
        }

        @Test
        @DisplayName("名称包含规则应匹配名称的一部分以及命中目录的子级")
        void checkFileIsHidden_nameContains_shouldMatchPartialNameAndDescendants() {
            FilterConfig config = createFilterConfig(null, FilterConfigHiddenModeEnum.HIDDEN);
            config.setMatchMode(StorageRuleMatchModeEnum.FOLDER_NAME_CONTAINS);
            config.setMatchTarget("Thumbs.db");
            new StorageRuleMatchModeAssembler().fillForPersist(config);
            when(filterConfigQueryService.findByStorageId(1)).thenReturn(List.of(config));

            assertTrue(filterConfigService.checkFileIsHidden(1, "/backup-Thumbs.db.old"));
            assertTrue(filterConfigService.checkFileIsHidden(1, "/Thumbs.db-folder/child/file.txt"));
            assertFalse(filterConfigService.checkFileIsHidden(1, "/ThumbsXdb-folder/child/file.txt"));
        }

        @Test
        @DisplayName("扩展名规则只匹配文件路径末尾的扩展名")
        void checkFileIsHidden_fileExtension_shouldNotMatchOtherSuffixOrParent() {
            FilterConfig config = createFilterConfig(null, FilterConfigHiddenModeEnum.HIDDEN);
            config.setMatchMode(StorageRuleMatchModeEnum.FILE_EXTENSION);
            config.setMatchTarget("db");
            new StorageRuleMatchModeAssembler().fillForPersist(config);
            when(filterConfigQueryService.findByStorageId(1)).thenReturn(List.of(config));

            assertFalse(filterConfigService.checkFileIsHidden(1, "/Thumbs.db.bak"));
            assertFalse(filterConfigService.checkFileIsHidden(1, "/Thumbs.dbx"));
            assertFalse(filterConfigService.checkFileIsHidden(1, "/folder.db/file.txt"));
        }

        @ParameterizedTest
        @ValueSource(booleans = {false, true})
        @DisplayName("整个目录只读取一次隐藏规则和豁免权限")
        void filterHiddenItems_readsRulesOnce(boolean ignoreHidden) {
            when(filterConfigQueryService.findByStorageId(1))
                    .thenReturn(List.of(createFilterConfig("/secret/**", FilterConfigHiddenModeEnum.HIDDEN)));
            when(userStorageSourceService.hasCurrentUserStorageOperatorPermission(1, FileOperatorTypeEnum.IGNORE_HIDDEN))
                    .thenReturn(ignoreHidden);
            FileItemResult hidden = new FileItemResult();
            hidden.setName("secret");
            FileItemResult visible = new FileItemResult();
            visible.setName("visible");
            var items = List.of(hidden, visible);

            assertEquals(ignoreHidden ? items : List.of(visible), filterConfigService.filterHiddenItems(1, items));
            verify(filterConfigQueryService).findByStorageId(1);
            verify(userStorageSourceService).hasCurrentUserStorageOperatorPermission(1, FileOperatorTypeEnum.IGNORE_HIDDEN);
        }

        @Test
        @DisplayName("命中过滤规则时应返回不可访问")
        void checkFileIsInaccessible_matchRule_shouldReturnTrue() {
            when(filterConfigQueryService.findByStorageId(1))
                    .thenReturn(List.of(createFilterConfig("/secret/**", FilterConfigHiddenModeEnum.INACCESSIBLE)));

            boolean result = filterConfigService.checkFileIsInaccessible(1, "/secret/file.txt");

            assertTrue(result);
        }

        @Test
        @DisplayName("有忽略隐藏权限时应返回不隐藏")
        void checkFileIsHidden_ignoreHiddenPermission_shouldReturnFalse() {
            when(filterConfigQueryService.findByStorageId(1))
                    .thenReturn(List.of(createFilterConfig("/secret/**", FilterConfigHiddenModeEnum.HIDDEN)));
            when(userStorageSourceService.hasCurrentUserStorageOperatorPermission(1, FileOperatorTypeEnum.IGNORE_HIDDEN))
                    .thenReturn(true);

            boolean result = filterConfigService.checkFileIsHidden(1, "/secret/file.txt");

            assertFalse(result);
        }

        @Test
        @DisplayName("禁止下载规则应匹配父路径或文件名")
        void checkFileIsDisableDownload_shouldMatchParentPathOrFileName() {
            when(filterConfigQueryService.findByStorageId(1))
                    .thenReturn(List.of(createFilterConfig("/secret/", FilterConfigHiddenModeEnum.DISABLE_DOWNLOAD)));

            boolean result = filterConfigService.checkFileIsDisableDownload(1, "/secret/file.txt");

            assertTrue(result);
        }

        @Test
        @DisplayName("文件本身命中禁止访问规则时应禁止下载")
        void checkFileIsDisableDownload_inaccessibleFile_shouldReturnTrue() {
            when(filterConfigQueryService.findByStorageId(1))
                    .thenReturn(List.of(createFilterConfig("/private/**", FilterConfigHiddenModeEnum.INACCESSIBLE)));

            boolean result = filterConfigService.checkFileIsDisableDownload(1, "/private/keys/id_rsa");

            assertTrue(result);
        }

        @Test
        @DisplayName("禁止访问规则只匹配上级目录本身时不应禁止下载其中的文件")
        void checkFileIsDisableDownload_inaccessibleParentOnly_shouldReturnFalse() {
            when(filterConfigQueryService.findByStorageId(1))
                    .thenReturn(List.of(createFilterConfig("/private", FilterConfigHiddenModeEnum.INACCESSIBLE)));

            boolean result = filterConfigService.checkFileIsDisableDownload(1, "/private/file.txt");

            assertFalse(result);
        }

        @Test
        @DisplayName("禁止访问和禁止下载只按对应模式的规则判断，仅隐藏规则不影响访问和下载")
        void checkFileIsInaccessibleAndDisableDownload_hiddenRuleOnly_shouldReturnFalse() {
            when(filterConfigQueryService.findByStorageId(1))
                    .thenReturn(List.of(createFilterConfig("/secret/**", FilterConfigHiddenModeEnum.HIDDEN)));

            assertTrue(filterConfigService.checkFileIsHidden(1, "/secret/file.txt"));
            assertFalse(filterConfigService.checkFileIsInaccessible(1, "/secret/file.txt"));
            assertFalse(filterConfigService.checkFileIsDisableDownload(1, "/secret/file.txt"));
        }

        @Test
        @DisplayName("已入库的规则表达式不合法时访问判断应抛出带存储源 ID 的异常而不是放行")
        void checkFileIsHidden_invalidStoredExpression_shouldThrowWithStorageId() {
            when(filterConfigQueryService.findByStorageId(9))
                    .thenReturn(List.of(createFilterConfig("/logs/{", FilterConfigHiddenModeEnum.HIDDEN)));

            BizException exception = assertThrows(BizException.class,
                    () -> filterConfigService.checkFileIsHidden(9, "/logs/a.log"));

            assertEquals(ErrorCode.SYSTEM_ERROR.getCode(), exception.getCode());
            assertTrue(exception.getMessage().contains("存储源 9"), exception.getMessage());
            assertTrue(exception.getMessage().contains("/logs/{"), exception.getMessage());
        }

    }

    @Nested
    @DisplayName("生效时间区间")
    class EffectiveTimeTest {

        @Test
        @DisplayName("规则已过期时不隐藏文件")
        void checkFileIsHidden_expiredRule_shouldReturnFalse() {
            FilterConfig config = createFilterConfig("/secret/**", FilterConfigHiddenModeEnum.HIDDEN);
            config.setEffectiveEndTime(new Date(System.currentTimeMillis() - 86_400_000L));
            when(filterConfigQueryService.findByStorageId(1)).thenReturn(List.of(config));

            boolean result = filterConfigService.checkFileIsHidden(1, "/secret/file.txt");

            assertFalse(result);
        }

        @Test
        @DisplayName("规则未到生效时间时不隐藏文件")
        void checkFileIsHidden_notYetEffective_shouldReturnFalse() {
            FilterConfig config = createFilterConfig("/secret/**", FilterConfigHiddenModeEnum.HIDDEN);
            config.setEffectiveStartTime(new Date(System.currentTimeMillis() + 86_400_000L));
            when(filterConfigQueryService.findByStorageId(1)).thenReturn(List.of(config));

            boolean result = filterConfigService.checkFileIsHidden(1, "/secret/file.txt");

            assertFalse(result);
        }

    }

    @Nested
    @DisplayName("事件委托")
    class EventDelegateTest {

        @Test
        @DisplayName("复制存储源时应委托命令服务复制规则")
        void onStorageSourceCopy_shouldDelegateToCommandService() {
            List<FilterConfig> filterConfigList = List.of(createFilterConfig("*.tmp", FilterConfigHiddenModeEnum.HIDDEN));
            when(filterConfigQueryService.findByStorageId(1)).thenReturn(filterConfigList);

            filterConfigService.onStorageSourceCopy(new StorageSourceCopyEvent(1, 2));

            verify(filterConfigCommandService).copyToStorageId(2, filterConfigList);
        }

    }

    private FilterConfig createFilterConfig(String expression, FilterConfigHiddenModeEnum mode) {
        FilterConfig filterConfig = new FilterConfig();
        filterConfig.setStorageId(1);
        filterConfig.setExpression(expression);
        filterConfig.setMode(mode);
        filterConfig.setDescription("测试规则");
        return filterConfig;
    }

}