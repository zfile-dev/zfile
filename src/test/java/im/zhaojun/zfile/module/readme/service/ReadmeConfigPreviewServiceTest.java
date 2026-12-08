package im.zhaojun.zfile.module.readme.service;

import im.zhaojun.zfile.module.readme.model.entity.ReadmeConfig;
import im.zhaojun.zfile.module.readme.model.enums.ReadmePathModeEnum;
import im.zhaojun.zfile.module.readme.model.request.ReadmeConfigPreviewRequest;
import im.zhaojun.zfile.module.storage.model.dto.FolderRulePreviewDTO;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageRuleMatchModeEnum;
import im.zhaojun.zfile.module.storage.model.request.BrowseStorageContentRequest;
import im.zhaojun.zfile.module.storage.model.result.StorageContentBrowseItemResult;
import im.zhaojun.zfile.module.storage.model.result.StorageContentBrowseResult;
import im.zhaojun.zfile.module.storage.service.FolderRulePreviewSupport;
import im.zhaojun.zfile.module.storage.service.StorageContentBrowseService;
import im.zhaojun.zfile.module.storage.service.StorageRuleMatchModeAssembler;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link ReadmeConfigPreviewService} 单元测试.
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ReadmeConfigPreviewService 单元测试")
class ReadmeConfigPreviewServiceTest {

    @Mock
    private StorageContentBrowseService storageContentBrowseService;

    @Mock
    private UserStorageSourceService userStorageSourceService;

    @InjectMocks
    private FolderRulePreviewSupport folderRulePreviewSupport;

    private ReadmeConfigPreviewService readmeConfigPreviewService;

    @BeforeEach
    void setUp() {
        readmeConfigPreviewService = new ReadmeConfigPreviewService(folderRulePreviewSupport, new StorageRuleMatchModeAssembler());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "/public/**")
    @DisplayName("草稿按匹配模式和目标预览, 与保存后的范围一致")
    void preview_draftRule_shouldMatchByModeAndTarget(String expression) {
        mockBrowse(folder("private", "/private", "/users/alice/private"),
                folder("public", "/public", "/users/alice/public"));
        ReadmeConfig draft = rule(expression, ReadmePathModeEnum.RELATIVE);
        draft.setMatchMode(StorageRuleMatchModeEnum.FOLDER_AND_DESCENDANTS);
        draft.setMatchTarget("/private");

        FolderRulePreviewDTO result = readmeConfigPreviewService.preview(1, request(draft));

        assertEquals(0, result.getItems().get(0).getMatchedRuleIndex());
        assertNull(result.getItems().get(1).getMatchedRuleIndex());
    }

    @Test
    @DisplayName("相对路径规则按用户可见路径匹配, 绝对路径规则按存储源完整路径匹配")
    void preview_shouldMatchByPathMode() {
        mockBrowse(folder("music", "/music", "/users/alice/music"));

        FolderRulePreviewDTO relative = readmeConfigPreviewService.preview(1,
                request(rule("/music", ReadmePathModeEnum.RELATIVE)));
        FolderRulePreviewDTO relativeMiss = readmeConfigPreviewService.preview(1,
                request(rule("/users/alice/music", ReadmePathModeEnum.RELATIVE)));
        FolderRulePreviewDTO absolute = readmeConfigPreviewService.preview(1,
                request(rule("/users/alice/music", ReadmePathModeEnum.ABSOLUTE)));
        FolderRulePreviewDTO absoluteMiss = readmeConfigPreviewService.preview(1,
                request(rule("/music", ReadmePathModeEnum.ABSOLUTE)));

        assertEquals(0, relative.getItems().get(0).getMatchedRuleIndex());
        assertNull(relativeMiss.getItems().get(0).getMatchedRuleIndex());
        assertEquals(0, absolute.getItems().get(0).getMatchedRuleIndex());
        assertNull(absoluteMiss.getItems().get(0).getMatchedRuleIndex());
    }

    @Test
    @DisplayName("多条规则命中时取第一条, 并只浏览目录")
    void preview_shouldTakeFirstRuleAndBrowseFoldersOnly() {
        mockBrowse(folder("music", "/music", "/music"));

        FolderRulePreviewDTO result = readmeConfigPreviewService.preview(1,
                request(rule("/other", ReadmePathModeEnum.RELATIVE), rule("/**", ReadmePathModeEnum.RELATIVE),
                        rule("/music", ReadmePathModeEnum.RELATIVE)));

        assertEquals(1, result.getItems().get(0).getMatchedRuleIndex());
        assertFalse(result.isExempt());
        ArgumentCaptor<BrowseStorageContentRequest> captor = ArgumentCaptor.forClass(BrowseStorageContentRequest.class);
        verify(storageContentBrowseService).browse(eq(1), captor.capture());
        assertFalse(captor.getValue().getIncludeFiles());
        assertEquals("/home/alice", captor.getValue().getRootPath());
    }

    private void mockBrowse(StorageContentBrowseItemResult... items) {
        when(userStorageSourceService.getRootPathOrRoot(2, 1)).thenReturn("/home/alice");
        StorageContentBrowseResult browseResult = new StorageContentBrowseResult();
        browseResult.setVisiblePath("/");
        browseResult.setStoragePath("/users/alice");
        browseResult.setItems(new ArrayList<>(List.of(items)));
        when(storageContentBrowseService.browse(eq(1), any(BrowseStorageContentRequest.class))).thenReturn(browseResult);
    }

    private StorageContentBrowseItemResult folder(String name, String visiblePath, String storagePath) {
        StorageContentBrowseItemResult item = new StorageContentBrowseItemResult();
        item.setName(name);
        item.setType(FileTypeEnum.FOLDER);
        item.setVisibleFullPath(visiblePath);
        item.setStorageFullPath(storagePath);
        return item;
    }

    private ReadmeConfigPreviewRequest request(ReadmeConfig... rules) {
        ReadmeConfigPreviewRequest request = new ReadmeConfigPreviewRequest();
        request.setUserId(2);
        request.setPath("/");
        request.setRules(List.of(rules));
        return request;
    }

    private ReadmeConfig rule(String expression, ReadmePathModeEnum pathMode) {
        ReadmeConfig readmeConfig = new ReadmeConfig();
        readmeConfig.setExpression(expression);
        readmeConfig.setPathMode(pathMode);
        return readmeConfig;
    }

}