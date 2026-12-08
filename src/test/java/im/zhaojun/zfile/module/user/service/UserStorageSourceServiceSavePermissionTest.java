package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.storage.service.StorageSourceCapabilityService;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import im.zhaojun.zfile.module.user.model.request.SaveStorageUserPermissionRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link UserStorageSourceService#saveStoragePermission} 校验与限速归一化单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("存储源视角保存权限-校验与归一化")
class UserStorageSourceServiceSavePermissionTest {

    @Mock
    private StorageSourceCapabilityService storageSourceCapabilityService;

    @Mock
    private UserStorageSourceCommandService userStorageSourceCommandService;

    @Spy
    private UserStorageRootPathNormalizer userStorageRootPathNormalizer;

    @Mock
    private UserQueryService userQueryService;

    @InjectMocks
    private UserStorageSourceService userStorageSourceService;

    private SaveStorageUserPermissionRequest.Item item(Integer userId, String rootPath,
                                                       Integer download, Integer upload) {
        SaveStorageUserPermissionRequest.Item item = new SaveStorageUserPermissionRequest.Item();
        item.setUserId(userId);
        item.setRootPath(rootPath);
        item.setEnable(true);
        item.setProxyLimitSpeed(download);
        item.setProxyUploadLimitSpeed(upload);
        item.setPermissions(Set.of("preview"));
        return item;
    }

    private SaveStorageUserPermissionRequest request(SaveStorageUserPermissionRequest.Item... items) {
        SaveStorageUserPermissionRequest request = new SaveStorageUserPermissionRequest();
        request.setStorageSourceId(10);
        request.setUserPermissionList(List.of(items));
        return request;
    }

    @Test
    @DisplayName("存储源视角保存模板保留变量并校验用户名")
    void save_template_shouldValidateUsername() {
        var user = new im.zhaojun.zfile.module.user.model.entity.User();
        user.setUsername("alice");
        when(userQueryService.getById(UserConstant.NEW_USER_TEMPLATE_ID)).thenReturn(user);
        userStorageSourceService.saveStoragePermission(request(item(UserConstant.NEW_USER_TEMPLATE_ID,
                "/users/${username}/${month}", null, null)));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<UserStorageSource>> captor = ArgumentCaptor.forClass(List.class);
        verify(userStorageSourceCommandService).saveByStorageId(org.mockito.ArgumentMatchers.eq(10), captor.capture());
        assertEquals("/users/${username}/${month}", captor.getValue().getFirst().getRootPath());
        user.setUsername("../admin");
        assertThrows(BizException.class, () -> userStorageSourceService.saveStoragePermission(
                request(item(UserConstant.NEW_USER_TEMPLATE_ID, "/users/${username}", null, null))));
        assertThrows(BizException.class, () -> userStorageSourceService.saveStoragePermission(
                request(item(17, "/users/${username}", null, null))));
    }

    @Nested
    @DisplayName("参数校验")
    class ValidationTest {

        @Test
        @DisplayName("空列表直接返回，不调用命令服务")
        void save_emptyList_shouldNoop() {
            SaveStorageUserPermissionRequest request = new SaveStorageUserPermissionRequest();
            request.setStorageSourceId(10);
            request.setUserPermissionList(List.of());

            userStorageSourceService.saveStoragePermission(request);

            verify(userStorageSourceCommandService, never()).saveByStorageId(org.mockito.ArgumentMatchers.any(),
                    org.mockito.ArgumentMatchers.anyList());
        }

        @Test
        @DisplayName("用户 ID 为空抛异常")
        void save_nullUserId_shouldThrow() {
            assertThrows(BizException.class,
                    () -> userStorageSourceService.saveStoragePermission(request(item(null, "/", null, null))));
        }

        @Test
        @DisplayName("根目录为空抛异常")
        void save_blankRootPath_shouldThrow() {
            assertThrows(BizException.class,
                    () -> userStorageSourceService.saveStoragePermission(request(item(1, "  ", null, null))));
        }

    }

    @Nested
    @DisplayName("限速归一化")
    class LimitNormalizeTest {

        @Test
        @DisplayName("存储源不可配置下载限速时强制置 null")
        void save_downloadNotConfigurable_shouldNullifyDownload() {
            when(storageSourceCapabilityService.isProxyDownloadLimitConfigurable(10)).thenReturn(false);
            when(storageSourceCapabilityService.isProxyUploadLimitConfigurable(10)).thenReturn(true);

            userStorageSourceService.saveStoragePermission(request(item(1, "/", 1024, 512)));

            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<UserStorageSource>> captor = ArgumentCaptor.forClass(List.class);
            verify(userStorageSourceCommandService).saveByStorageId(org.mockito.ArgumentMatchers.eq(10),
                    captor.capture());
            UserStorageSource row = captor.getValue().get(0);
            assertNull(row.getProxyLimitSpeed(), "不可配置时下载限速应被置 null");
            assertEquals(512, row.getProxyUploadLimitSpeed(), "可配置时上传限速应保留");
        }

        @Test
        @DisplayName("两向都可配置时保留限速值")
        void save_bothConfigurable_shouldKeepLimits() {
            when(storageSourceCapabilityService.isProxyDownloadLimitConfigurable(10)).thenReturn(true);
            when(storageSourceCapabilityService.isProxyUploadLimitConfigurable(10)).thenReturn(true);

            userStorageSourceService.saveStoragePermission(request(item(1, "/team", 1024, 512)));

            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<UserStorageSource>> captor = ArgumentCaptor.forClass(List.class);
            verify(userStorageSourceCommandService).saveByStorageId(org.mockito.ArgumentMatchers.eq(10),
                    captor.capture());
            UserStorageSource row = captor.getValue().get(0);
            assertEquals(1024, row.getProxyLimitSpeed());
            assertEquals(512, row.getProxyUploadLimitSpeed());
            assertEquals("/team", row.getRootPath());
        }

        @Test
        @DisplayName("保存时规范化重复分隔符和尾分隔符")
        void save_nonCanonicalRootPath_shouldNormalize() {
            when(storageSourceCapabilityService.isProxyDownloadLimitConfigurable(10)).thenReturn(true);
            when(storageSourceCapabilityService.isProxyUploadLimitConfigurable(10)).thenReturn(true);

            userStorageSourceService.saveStoragePermission(request(item(1, " /team//docs/ ", null, null)));

            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<UserStorageSource>> captor = ArgumentCaptor.forClass(List.class);
            verify(userStorageSourceCommandService).saveByStorageId(org.mockito.ArgumentMatchers.eq(10),
                    captor.capture());
            assertEquals("/team/docs", captor.getValue().get(0).getRootPath());
        }

    }

}