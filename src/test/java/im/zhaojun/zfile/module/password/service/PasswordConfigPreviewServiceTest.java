package im.zhaojun.zfile.module.password.service;

import im.zhaojun.zfile.module.password.model.entity.PasswordConfig;
import im.zhaojun.zfile.module.password.model.enums.PasswordMatchModeEnum;
import im.zhaojun.zfile.module.password.model.request.PasswordConfigPreviewRequest;
import im.zhaojun.zfile.module.storage.model.dto.FolderRulePreviewDTO;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.request.BrowseStorageContentRequest;
import im.zhaojun.zfile.module.storage.model.result.StorageContentBrowseItemResult;
import im.zhaojun.zfile.module.storage.model.result.StorageContentBrowseResult;
import im.zhaojun.zfile.module.storage.service.FolderRulePreviewSupport;
import im.zhaojun.zfile.module.storage.service.StorageContentBrowseService;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * {@link PasswordConfigPreviewService} 单元测试.
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PasswordConfigPreviewService 单元测试")
class PasswordConfigPreviewServiceTest {

    @Mock
    private StorageContentBrowseService storageContentBrowseService;

    @Mock
    private UserStorageSourceService userStorageSourceService;

    @InjectMocks
    private FolderRulePreviewSupport folderRulePreviewSupport;

    private PasswordConfigPreviewService passwordConfigPreviewService;

    @BeforeEach
    void setUp() {
        passwordConfigPreviewService = new PasswordConfigPreviewService(folderRulePreviewSupport, new PasswordRuleAssembler());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "/users/alice/public/**")
    @DisplayName("草稿按匹配模式和目标预览, 与保存后的范围一致")
    void preview_draftRule_shouldMatchByModeAndTarget(String expression) {
        mockBrowse("/", "/users/alice", folder("private", "/private", "/users/alice/private"),
                folder("public", "/public", "/users/alice/public"));
        PasswordConfig draft = rule(expression);
        draft.setMatchMode(PasswordMatchModeEnum.FOLDER_AND_DESCENDANTS);
        draft.setMatchTarget("/users/alice/private");

        FolderRulePreviewDTO result = passwordConfigPreviewService.preview(1, request(draft));

        assertEquals(0, result.getItems().get(0).getMatchedRuleIndex());
        assertNull(result.getItems().get(1).getMatchedRuleIndex());
    }

    @Test
    @DisplayName("按存储源内完整路径匹配, 第一条命中的规则生效")
    void preview_shouldMatchStoragePathAndTakeFirstRule() {
        mockBrowse("/", "/users/alice", folder("private", "/private", "/users/alice/private"),
                folder("public", "/public", "/users/alice/public"));

        FolderRulePreviewDTO result = passwordConfigPreviewService.preview(1,
                request(rule("/users/alice/**"), rule("/users/alice/private/**")));

        assertEquals(0, result.getItems().get(0).getMatchedRuleIndex());
        assertEquals(0, result.getItems().get(1).getMatchedRuleIndex());
        assertEquals(0, result.getCurrent().getMatchedRuleIndex());
    }

    @Test
    @DisplayName("不在生效期内的规则被跳过")
    void preview_inactiveRule_shouldBeSkipped() {
        mockBrowse("/", "/", folder("private", "/private", "/private"));
        PasswordConfig scheduled = rule("/private/**");
        scheduled.setEffectiveStartTime(new Date(2_000_000_000_000L));
        PasswordConfigPreviewRequest request = request(scheduled, rule("/private"));
        request.setAt(new Date(1_000_000_000_000L));

        assertEquals(1, passwordConfigPreviewService.preview(1, request).getItems().get(0).getMatchedRuleIndex());

        request.setAt(new Date(2_000_000_000_001L));
        assertEquals(0, passwordConfigPreviewService.preview(1, request).getItems().get(0).getMatchedRuleIndex());
    }

    @Test
    @DisplayName("预览用户有忽略密码权限时不受规则限制")
    void preview_ignorePasswordUser_shouldBeExempt() {
        mockBrowse("/", "/", folder("private", "/private", "/private"));
        when(userStorageSourceService.hasUserStorageOperatorPermission(2, 1, FileOperatorTypeEnum.IGNORE_PASSWORD))
                .thenReturn(true);

        FolderRulePreviewDTO result = passwordConfigPreviewService.preview(1, request(rule("/private")));

        assertTrue(result.isExempt());
        assertNull(result.getItems().get(0).getMatchedRuleIndex());
    }

    private void mockBrowse(String visiblePath, String storagePath, StorageContentBrowseItemResult... items) {
        StorageContentBrowseResult browseResult = new StorageContentBrowseResult();
        browseResult.setVisiblePath(visiblePath);
        browseResult.setStoragePath(storagePath);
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

    private PasswordConfigPreviewRequest request(PasswordConfig... rules) {
        PasswordConfigPreviewRequest request = new PasswordConfigPreviewRequest();
        request.setUserId(2);
        request.setPath("/");
        request.setRules(List.of(rules));
        return request;
    }

    private PasswordConfig rule(String expression) {
        PasswordConfig passwordConfig = new PasswordConfig();
        passwordConfig.setExpression(expression);
        passwordConfig.setPassword("123");
        return passwordConfig;
    }

}