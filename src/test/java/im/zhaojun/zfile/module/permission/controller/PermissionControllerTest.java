package im.zhaojun.zfile.module.permission.controller;

import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.permission.model.result.SimplePermissionGroupResult;
import im.zhaojun.zfile.module.permission.model.result.SimplePermissionItemResult;
import im.zhaojun.zfile.module.permission.service.DefaultPermissionItemCustomizer;
import im.zhaojun.zfile.module.storage.service.ActiveContentSecurityService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 权限控制器测试
 *
 * @author zhaojun
 */
@DisplayName("权限控制器测试")
class PermissionControllerTest {

    private final ActiveContentSecurityService activeContentSecurityService = mock(ActiveContentSecurityService.class);

    private final PermissionController controller = new PermissionController(new DefaultPermissionItemCustomizer(),
            activeContentSecurityService);

    private SimplePermissionGroupResult findGroupOf(String value) {
        return controller.listSimpleGrouped().getData().stream()
                .filter(g -> g.getPermissions().stream().anyMatch(p -> value.equals(p.getValue())))
                .findFirst()
                .orElseThrow();
    }

    private SimplePermissionItemResult findItem(String value) {
        return findGroupOf(value).getPermissions().stream()
                .filter(p -> value.equals(p.getValue()))
                .findFirst()
                .orElseThrow();
    }

    @Test
    @DisplayName("上传可执行内容的说明随在线预览开关变化")
    void listSimpleGrouped_uploadActiveContentTipsFollowPreviewSetting() {
        when(activeContentSecurityService.isActiveContentPreviewAllowed()).thenReturn(false);
        assertTrue(findItem("uploadActiveContent").getTips()
                .endsWith(PermissionController.ACTIVE_CONTENT_PREVIEW_OFF_TIPS));

        when(activeContentSecurityService.isActiveContentPreviewAllowed()).thenReturn(true);
        assertTrue(findItem("uploadActiveContent").getTips()
                .endsWith(PermissionController.ACTIVE_CONTENT_PREVIEW_ON_TIPS));
        assertFalse(findItem("upload").getTips() != null
                && findItem("upload").getTips().contains(PermissionController.ACTIVE_CONTENT_PREVIEW_ON_TIPS));
    }

    @Test
    @DisplayName("分组列表不包含已废弃的 available 权限")
    void listSimpleGrouped_excludesDeprecated() {
        AjaxJson<List<SimplePermissionGroupResult>> grouped = controller.listSimpleGrouped();

        assertFalse(grouped.getData().isEmpty());
        assertTrue(grouped.getData().stream()
                        .flatMap(g -> g.getPermissions().stream())
                        .noneMatch(p -> "available".equals(p.getValue())),
                "分组列表不应包含已废弃的 available 权限");
    }

    @Test
    @DisplayName("分组按顺序排列")
    void listSimpleGrouped_groupsAreSorted() {
        List<SimplePermissionGroupResult> groups = controller.listSimpleGrouped().getData();

        assertTrue(groups.size() > 1, "至少需要两个分组才能验证排序");
        for (int i = 0; i < groups.size() - 1; i++) {
            assertTrue(groups.get(i).getOrder() <= groups.get(i + 1).getOrder(),
                    "分组应按 order 排序");
        }
    }

}