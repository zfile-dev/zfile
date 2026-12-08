package im.zhaojun.zfile.module.filter.service;

import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.filter.model.dto.FilterConfigPreviewDTO;
import im.zhaojun.zfile.module.filter.model.dto.FilterConfigPreviewItemDTO;
import im.zhaojun.zfile.module.filter.model.entity.FilterConfig;
import im.zhaojun.zfile.module.filter.model.enums.FilterConfigHiddenModeEnum;
import im.zhaojun.zfile.module.filter.model.request.FilterConfigPreviewRequest;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.request.BrowseStorageContentRequest;
import im.zhaojun.zfile.module.storage.model.result.StorageContentBrowseItemResult;
import im.zhaojun.zfile.module.storage.model.result.StorageContentBrowseResult;
import im.zhaojun.zfile.module.storage.service.StorageContentBrowseService;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link FilterConfigPreviewService} 单元测试.
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("FilterConfigPreviewService 单元测试")
class FilterConfigPreviewServiceTest {

    @Mock
    private StorageContentBrowseService storageContentBrowseService;

    @Mock
    private UserStorageSourceService userStorageSourceService;

    @InjectMocks
    private FilterConfigPreviewService filterConfigPreviewService;

    @Test
    @DisplayName("按规则判断隐藏、目录禁止访问和文件禁止下载")
    void preview_shouldEvaluateEachItem() {
        mockBrowse("/", item("private", FileTypeEnum.FOLDER, "/private"),
                item("backup.log", FileTypeEnum.FILE, "/backup.log"),
                item("readme.md", FileTypeEnum.FILE, "/readme.md"));
        FilterConfigPreviewRequest request = request(
                rule("/private", FilterConfigHiddenModeEnum.INACCESSIBLE),
                rule("/{,**/}*.log", FilterConfigHiddenModeEnum.INACCESSIBLE));

        FilterConfigPreviewDTO result = filterConfigPreviewService.preview(1, request);

        FilterConfigPreviewItemDTO folder = result.getItems().get(0);
        assertTrue(folder.isHidden());
        assertTrue(folder.isAccessDenied());
        assertEquals(List.of(0), folder.getMatchedRuleIndexes());
        FilterConfigPreviewItemDTO log = result.getItems().get(1);
        assertTrue(log.isHidden());
        assertFalse(log.isAccessDenied());
        assertTrue(log.isDownloadDenied());
        FilterConfigPreviewItemDTO readme = result.getItems().get(2);
        assertFalse(readme.isHidden());
        assertFalse(readme.isDownloadDenied());
    }

    @Test
    @DisplayName("上级目录命中禁止下载规则时文件禁止下载但不隐藏")
    void preview_parentDisableDownload_shouldDenyDownloadOnly() {
        mockBrowse("/movies", item("a.iso", FileTypeEnum.FILE, "/movies/a.iso"));
        FilterConfigPreviewRequest request = request(rule("/movies", FilterConfigHiddenModeEnum.DISABLE_DOWNLOAD));
        request.setPath("/movies");

        FilterConfigPreviewDTO result = filterConfigPreviewService.preview(1, request);

        FilterConfigPreviewItemDTO file = result.getItems().get(0);
        assertFalse(file.isHidden());
        assertTrue(file.isDownloadDenied());
        assertEquals(List.of(0), file.getParentDownloadRuleIndexes());
        assertTrue(result.getCurrent().isHidden());
    }

    @Test
    @DisplayName("按模拟时间判断规则是否生效")
    void preview_atBeforeStart_shouldIgnoreScheduledRule() {
        mockBrowse("/", item("exam", FileTypeEnum.FOLDER, "/exam"));
        FilterConfig scheduled = rule("/exam/**", FilterConfigHiddenModeEnum.INACCESSIBLE);
        scheduled.setEffectiveStartTime(new Date(2_000_000_000_000L));
        FilterConfigPreviewRequest request = request(scheduled);

        request.setAt(new Date(1_000_000_000_000L));
        assertFalse(filterConfigPreviewService.preview(1, request).getItems().get(0).isAccessDenied());

        request.setAt(new Date(2_000_000_000_001L));
        assertTrue(filterConfigPreviewService.preview(1, request).getItems().get(0).isAccessDenied());
    }

    @Test
    @DisplayName("预览用户有忽略隐藏权限时不受规则限制")
    void preview_ignoreHiddenUser_shouldBeExempt() {
        mockBrowse("/", item("private", FileTypeEnum.FOLDER, "/private"));
        when(userStorageSourceService.hasUserStorageOperatorPermission(5, 1, FileOperatorTypeEnum.IGNORE_HIDDEN))
                .thenReturn(true);
        FilterConfigPreviewRequest request = request(rule("/private", FilterConfigHiddenModeEnum.INACCESSIBLE));
        request.setUserId(5);

        FilterConfigPreviewDTO result = filterConfigPreviewService.preview(1, request);

        assertTrue(result.isExempt());
        assertFalse(result.getItems().get(0).isHidden());
        assertTrue(result.getItems().get(0).getMatchedRuleIndexes().isEmpty());
    }

    @Test
    @DisplayName("按预览用户的根路径浏览目录")
    void preview_shouldBrowseWithUserRootPath() {
        when(userStorageSourceService.getRootPathOrRoot(2, 1)).thenReturn("/home/alice");
        mockBrowse("/");

        FilterConfigPreviewDTO result = filterConfigPreviewService.preview(1, request());

        ArgumentCaptor<BrowseStorageContentRequest> captor = ArgumentCaptor.forClass(BrowseStorageContentRequest.class);
        verify(storageContentBrowseService).browse(eq(1), captor.capture());
        assertEquals("/home/alice", captor.getValue().getRootPath());
        assertEquals("/home/alice", result.getRootPath());
    }

    @Test
    @DisplayName("规则缺少过滤模式时拒绝请求")
    void preview_ruleWithoutMode_shouldThrow() {
        FilterConfigPreviewRequest request = request(rule("/a", null));

        assertThrows(BizException.class, () -> filterConfigPreviewService.preview(1, request));
    }

    private void mockBrowse(String path, StorageContentBrowseItemResult... items) {
        StorageContentBrowseResult browseResult = new StorageContentBrowseResult();
        browseResult.setVisiblePath(path);
        browseResult.setItems(new ArrayList<>(Arrays.asList(items)));
        when(storageContentBrowseService.browse(eq(1), any(BrowseStorageContentRequest.class))).thenReturn(browseResult);
    }

    private StorageContentBrowseItemResult item(String name, FileTypeEnum type, String path) {
        StorageContentBrowseItemResult item = new StorageContentBrowseItemResult();
        item.setName(name);
        item.setType(type);
        item.setVisibleFullPath(path);
        return item;
    }

    private FilterConfigPreviewRequest request(FilterConfig... rules) {
        FilterConfigPreviewRequest request = new FilterConfigPreviewRequest();
        request.setUserId(2);
        request.setPath("/");
        request.setRules(Arrays.asList(rules));
        return request;
    }

    private FilterConfig rule(String expression, FilterConfigHiddenModeEnum mode) {
        FilterConfig filterConfig = new FilterConfig();
        filterConfig.setExpression(expression);
        filterConfig.setMode(mode);
        return filterConfig;
    }

}