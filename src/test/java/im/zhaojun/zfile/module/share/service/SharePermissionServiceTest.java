package im.zhaojun.zfile.module.share.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.share.model.dto.SharePermissionDTO;
import im.zhaojun.zfile.module.share.model.entity.ShareLink;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link SharePermissionService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("SharePermissionService 单元测试")
class SharePermissionServiceTest {

    @Mock
    private UserStorageSourceService userStorageSourceService;

    @Mock
    private StorageSourceService storageSourceService;

    @InjectMocks
    private SharePermissionService sharePermissionService;

    @Nested
    @DisplayName("resolveForCreate")
    class ResolveForCreateTest {

        @Test
        @DisplayName("未传入权限时取创建者拥有的预览、下载、批量下载和打包下载权限")
        void resolveForCreate_omitted_shouldUseCreatorPermission() {
            stubCreatorPermission("preview", "download", "packageDownload", "upload");

            SharePermissionDTO result = sharePermissionService.resolveForCreate(20, 1, null);

            assertEquals(new SharePermissionDTO(true, true, false, true), result);
        }

        @Test
        @DisplayName("未传入权限且创建者没有下载权限时不授予批量下载和打包下载")
        void resolveForCreate_omittedWithoutDownload_shouldNotGrantDependentPermission() {
            stubCreatorPermission("batchDownload", "packageDownload");

            SharePermissionDTO result = sharePermissionService.resolveForCreate(20, 1, null);

            assertEquals(new SharePermissionDTO(false, false, false, false), result);
        }

        @Test
        @DisplayName("传入创建者拥有的权限时原样采用")
        void resolveForCreate_requestedWithinCreator_shouldReturnRequested() {
            stubCreatorPermission("preview", "download", "batchDownload");
            SharePermissionDTO requested = new SharePermissionDTO(false, true, true, false);

            SharePermissionDTO result = sharePermissionService.resolveForCreate(20, 1, requested);

            assertEquals(new SharePermissionDTO(false, true, true, false), result);
        }

    }

    @Nested
    @DisplayName("validateWithinCreator")
    class ValidateWithinCreatorTest {

        @ParameterizedTest(name = "batchDownload={0}, packageDownload={1}")
        @CsvSource({"true, false", "false, true"})
        @DisplayName("批量下载或打包下载未同时允许下载时拒绝且不查询创建者权限")
        void validateWithinCreator_dependentWithoutDownload_shouldReject(boolean batchDownload, boolean packageDownload) {
            SharePermissionDTO permission = new SharePermissionDTO(true, false, batchDownload, packageDownload);

            BizException exception = assertThrows(BizException.class,
                    () -> sharePermissionService.validateWithinCreator(20, 1, permission));

            assertEquals(ErrorCode.BIZ_SHARE_PERMISSION_DEPENDENCY.getCode(), exception.getCode());
            verifyNoInteractions(userStorageSourceService);
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({
                "preview, true, false, false, false",
                "download, false, true, false, false",
                "batchDownload, false, true, true, false",
                "packageDownload, false, true, false, true"
        })
        @DisplayName("任一允许项不是创建者拥有的权限时拒绝")
        void validateWithinCreator_exceedCreator_shouldReject(String missing, boolean preview, boolean download,
                                                              boolean batchDownload, boolean packageDownload) {
            HashMap<String, Boolean> creatorPermission = new HashMap<>(Map.of(
                    "preview", true, "download", true, "batchDownload", true, "packageDownload", true));
            creatorPermission.put(missing, false);
            when(userStorageSourceService.getPermissionMapByUserIdAndStorageId(20, 1)).thenReturn(creatorPermission);
            SharePermissionDTO permission = new SharePermissionDTO(preview, download, batchDownload, packageDownload);

            BizException exception = assertThrows(BizException.class,
                    () -> sharePermissionService.validateWithinCreator(20, 1, permission));

            assertEquals(ErrorCode.BIZ_SHARE_PERMISSION_EXCEED.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("分享所属存储源已删除时只允许仅浏览")
        void validateWithinCreator_storageDeleted_shouldOnlyAllowBrowse() {
            ShareLink shareLink = new ShareLink();
            shareLink.setUserId(20);
            shareLink.setStorageKey("removed");
            when(storageSourceService.findIdByKey("removed")).thenReturn(null);
            when(userStorageSourceService.getPermissionMapByUserIdAndStorageId(20, null))
                    .thenReturn(new HashMap<>(Map.of("preview", false)));

            assertDoesNotThrow(() -> sharePermissionService.validateWithinCreator(shareLink,
                    new SharePermissionDTO(false, false, false, false)));
            BizException exception = assertThrows(BizException.class,
                    () -> sharePermissionService.validateWithinCreator(shareLink,
                            new SharePermissionDTO(true, false, false, false)));
            assertEquals(ErrorCode.BIZ_SHARE_PERMISSION_EXCEED.getCode(), exception.getCode());
        }

    }

    private void stubCreatorPermission(String... permissions) {
        HashMap<String, Boolean> map = new HashMap<>();
        for (String permission : permissions) {
            map.put(permission, true);
        }
        when(userStorageSourceService.getPermissionMapByUserIdAndStorageId(20, 1)).thenReturn(map);
    }

}