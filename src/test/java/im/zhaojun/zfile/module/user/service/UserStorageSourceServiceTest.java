package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import im.zhaojun.zfile.module.share.context.ShareAccessContext;
import im.zhaojun.zfile.testutil.StorageSourceContextTestSupport;
import im.zhaojun.zfile.module.storage.event.StorageSourceCopyEvent;
import im.zhaojun.zfile.module.storage.event.StorageSourceDeleteEvent;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceMapper;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceAllParamDTO;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceDTO;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.service.StorageSourceCapabilityService;
import im.zhaojun.zfile.module.storage.service.StorageSourceQueryService;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.user.event.UserCopyEvent;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.mapper.UserStorageSourceMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.response.StorageUserPermissionResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.mock;

/**
 * {@link UserStorageSourceService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("UserStorageSourceService 单元测试")
class UserStorageSourceServiceTest {

    @Mock
    private UserMapper userMapper;

    @Mock
    private StorageSourceMapper storageSourceMapper;

    @Mock
    private StorageSourceQueryService storageSourceQueryService;

    @Mock
    private StorageSourceCapabilityService storageSourceCapabilityService;

    @Mock
    private UserStorageSourceMapper userStorageSourceMapper;

    @Mock
    private UserStorageSourceQueryService userStorageSourceQueryService;

    @Mock
    private UserStorageSourceCommandService userStorageSourceCommandService;

    @Mock
    private UserQueryService userQueryService;

    @InjectMocks
    private UserStorageSourceService service;

    private Object originalAuthUserQueryService;

    @BeforeEach
    void setUp() {
        originalAuthUserQueryService = ReflectionTestUtils.getField(ZFileAuthUtil.class, "userQueryService");
    }

    @AfterEach
    void tearDown() {
        ShareAccessContext.clear();
        ReflectionTestUtils.setField(ZFileAuthUtil.class, "userQueryService", originalAuthUserQueryService);
    }

    @Nested
    @DisplayName("getStoragePermissionDetail")
    class GetStoragePermissionDetailTest {

        @ParameterizedTest
        @CsvSource({"1024, 2048", "0, 0", ","})
        @DisplayName("权限详情应分别返回存储源参考值和用户限速")
        void getStoragePermissionDetail_shouldExposeStorageLimitReferences(Integer downloadLimit, Integer uploadLimit) {
            StorageSource storage = new StorageSource();
            storage.setId(3);
            storage.setName("本地文件");
            StorageSourceAllParamDTO param = new StorageSourceAllParamDTO();
            param.setProxyLimitSpeed(downloadLimit);
            param.setProxyUploadLimitSpeed(uploadLimit);
            StorageSourceDTO storageDetail = new StorageSourceDTO();
            storageDetail.setStorageSourceAllParam(param);

            User user = new User();
            user.setId(20);
            UserStorageSource permission = new UserStorageSource();
            permission.setUserId(20);
            permission.setProxyLimitSpeed(5120);
            permission.setProxyUploadLimitSpeed(256);

            when(storageSourceMapper.selectById(3)).thenReturn(storage);
            when(storageSourceQueryService.findDTOById(3)).thenReturn(storageDetail);
            when(storageSourceCapabilityService.isProxyDownloadLimitConfigurable(3)).thenReturn(true);
            when(storageSourceCapabilityService.isProxyUploadLimitConfigurable(3)).thenReturn(true);
            when(userStorageSourceMapper.selectByStorageId(3)).thenReturn(List.of(permission));
            when(userMapper.selectList(any())).thenReturn(List.of(user));

            StorageUserPermissionResponse result = service.getStoragePermissionDetail(3);

            assertEquals(downloadLimit, result.getStorageProxyLimitSpeed());
            assertEquals(uploadLimit, result.getStorageProxyUploadLimitSpeed());
            assertEquals(1, result.getUserPermissionList().size());
            assertEquals(5120, result.getUserPermissionList().get(0).getProxyLimitSpeed());
            assertEquals(256, result.getUserPermissionList().get(0).getProxyUploadLimitSpeed());
        }

        @ParameterizedTest
        @CsvSource({"true, true", "false, false", ", false"})
        @DisplayName("权限详情应返回存储源是否开启搜索，未设置时视为未开启")
        void getStoragePermissionDetail_shouldExposeSearchEnable(Boolean storageSearchEnable, boolean expected) {
            StorageSource storage = new StorageSource();
            storage.setId(3);
            storage.setSearchEnable(storageSearchEnable);
            StorageSourceDTO storageDetail = new StorageSourceDTO();
            storageDetail.setStorageSourceAllParam(new StorageSourceAllParamDTO());

            when(storageSourceMapper.selectById(3)).thenReturn(storage);
            when(storageSourceQueryService.findDTOById(3)).thenReturn(storageDetail);
            when(userStorageSourceMapper.selectByStorageId(3)).thenReturn(List.of());
            when(userMapper.selectList(any())).thenReturn(List.of());

            StorageUserPermissionResponse result = service.getStoragePermissionDetail(3);

            assertEquals(expected, result.getSearchEnable());
        }

    }

    @Nested
    @DisplayName("addDefaultPermissionsForAllUsersInStorageSource")
    class AddDefaultPermissionsTest {

        @Test
        @DisplayName("用户有默认权限时应创建启用的存储源授权")
        void addDefaultPermissionsForAllUsersInStorageSource_withPermissions_shouldEnable() {
            User user = new User();
            user.setId(10);
            user.setUsername("demo");
            user.setDefaultPermissions(Set.of("download"));
            when(userMapper.selectList(any())).thenReturn(List.of(user));

            service.addDefaultPermissionsForAllUsersInStorageSource(2);

            ArgumentCaptor<UserStorageSource> captor = ArgumentCaptor.forClass(UserStorageSource.class);
            verify(userStorageSourceMapper).insert(captor.capture());
            assertEquals(10, captor.getValue().getUserId());
            assertEquals(2, captor.getValue().getStorageSourceId());
            assertEquals("/", captor.getValue().getRootPath());
            assertTrue(captor.getValue().getEnable());
            assertEquals(Set.of("download"), captor.getValue().getPermissions());
        }

        @Test
        @DisplayName("用户没有默认权限时应创建禁用的存储源授权")
        void addDefaultPermissionsForAllUsersInStorageSource_emptyPermissions_shouldDisable() {
            User user = new User();
            user.setId(10);
            user.setUsername("demo");
            user.setDefaultPermissions(Set.of());
            when(userMapper.selectList(any())).thenReturn(List.of(user));

            service.addDefaultPermissionsForAllUsersInStorageSource(2);

            ArgumentCaptor<UserStorageSource> captor = ArgumentCaptor.forClass(UserStorageSource.class);
            verify(userStorageSourceMapper).insert(captor.capture());
            assertFalse(captor.getValue().getEnable());
        }

    }

    @Nested
    @DisplayName("checkCurrentUserPermission")
    class CheckCurrentUserPermissionTest {

        @Test
        @DisplayName("用户未启用时应拒绝访问")
        void checkCurrentUserPermission_disabledUser_shouldReject() throws Exception {
            mockCurrentUser(10, false);

            boolean result = service.checkCurrentUserPermission(1, FileOperatorTypeEnum.DOWNLOAD);

            assertFalse(result);
        }

        @Test
        @DisplayName("存储源授权未启用时应拒绝访问")
        void checkCurrentUserPermission_disabledStoragePermission_shouldReject() throws Exception {
            mockCurrentUser(10, true);
            when(userStorageSourceQueryService.getByUserIdAndStorageId(10, 1))
                    .thenReturn(createUserStorageSource(false, Set.of(FileOperatorTypeEnum.DOWNLOAD.getValue())));

            boolean result = service.checkCurrentUserPermission(1, FileOperatorTypeEnum.DOWNLOAD);

            assertFalse(result);
        }

        @Test
        @DisplayName("仅校验可访问性时启用授权即可通过")
        void checkCurrentUserPermission_availableOnly_shouldAllowWhenEnabled() throws Exception {
            mockCurrentUser(10, true);
            when(userStorageSourceQueryService.getByUserIdAndStorageId(10, 1))
                    .thenReturn(createUserStorageSource(true, Set.of()));

            boolean result = service.checkCurrentUserPermission(1, null);

            assertTrue(result);
        }

        @Test
        @DisplayName("指定操作必须包含在权限集合中")
        void checkCurrentUserPermission_operatorPermission_shouldMatchPermissions() throws Exception {
            mockCurrentUser(10, true);
            when(userStorageSourceQueryService.getByUserIdAndStorageId(10, 1))
                    .thenReturn(createUserStorageSource(true, Set.of(FileOperatorTypeEnum.DOWNLOAD.getValue())));

            assertTrue(service.checkCurrentUserPermission(1, FileOperatorTypeEnum.DOWNLOAD));
            assertFalse(service.checkCurrentUserPermission(1, FileOperatorTypeEnum.DELETE));
        }

    }

    @ParameterizedTest(name = "在线编辑={0}, 上传={1}")
    @CsvSource({"true, true, true", "true, false, false", "false, true, false"})
    @DisplayName("OnlyOffice 编辑需要同时具备在线编辑和上传权限")
    void hasOnlyOfficeEditPermission_requiresEditAndUpload(boolean edit, boolean upload, boolean expected) {
        Set<String> permissions = new HashSet<>();
        if (edit) {
            permissions.add(FileOperatorTypeEnum.ONLYOFFICE_EDIT.getValue());
        }
        if (upload) {
            permissions.add(FileOperatorTypeEnum.UPLOAD.getValue());
        }
        when(userStorageSourceQueryService.getByUserIdAndStorageId(10, 1))
                .thenReturn(createUserStorageSource(true, permissions));

        assertEquals(expected, service.hasOnlyOfficeEditPermission(10, 1));
    }

    @ParameterizedTest(name = "authorized={0}, rootPath={1}")
    @CsvSource(nullValues = "null", value = {"false, null, /", "true, null, /", "true, '', /", "true, /home/alice, /home/alice"})
    @DisplayName("授权根路径未授权或为空时回退到根目录")
    void getRootPathOrRoot_fallsBackToSlash(boolean authorized, String rootPath, String expected) {
        UserStorageSource userStorageSource = null;
        if (authorized) {
            userStorageSource = createUserStorageSource(true, new HashSet<>());
            userStorageSource.setRootPath(rootPath);
        }
        when(userStorageSourceQueryService.getByUserIdAndStorageId(10, 1)).thenReturn(userStorageSource);

        assertEquals(expected, service.getRootPathOrRoot(10, 1));
    }

    @Nested
    @DisplayName("hasCurrentUserEnabledStorageOperatorPermission")
    class HasCurrentUserEnabledStorageOperatorPermissionTest {

        @Test
        @DisplayName("存储源授权未启用时应拒绝")
        void disabledStoragePermission_shouldReject() {
            ShareAccessContext.setShareAccess("share", "/", 10);
            when(userStorageSourceQueryService.getByUserIdAndStorageId(10, 1))
                    .thenReturn(createUserStorageSource(false, Set.of(FileOperatorTypeEnum.CUSTOM_SHARE_KEY.getValue())));

            assertFalse(service.hasCurrentUserEnabledStorageOperatorPermission(1, FileOperatorTypeEnum.CUSTOM_SHARE_KEY));
        }

        @Test
        @DisplayName("权限集合缺失时应拒绝")
        void nullPermissions_shouldReject() {
            ShareAccessContext.setShareAccess("share", "/", 10);
            when(userStorageSourceQueryService.getByUserIdAndStorageId(10, 1))
                    .thenReturn(createUserStorageSource(true, null));

            assertFalse(service.hasCurrentUserEnabledStorageOperatorPermission(1, FileOperatorTypeEnum.CUSTOM_SHARE_KEY));
        }

        @Test
        @DisplayName("授权启用且包含指定操作时应允许")
        void enabledWithPermission_shouldAllow() {
            ShareAccessContext.setShareAccess("share", "/", 10);
            when(userStorageSourceQueryService.getByUserIdAndStorageId(10, 1))
                    .thenReturn(createUserStorageSource(true, Set.of(FileOperatorTypeEnum.CUSTOM_SHARE_KEY.getValue())));

            assertTrue(service.hasCurrentUserEnabledStorageOperatorPermission(1, FileOperatorTypeEnum.CUSTOM_SHARE_KEY));
        }

    }

    @Nested
    @DisplayName("permissionMap")
    class PermissionMapTest {

        @Test
        @DisplayName("指定用户权限映射应按枚举完整生成")
        void getPermissionMapByUserIdAndStorageId_shouldBuildFullPermissionMap() {
            when(userStorageSourceQueryService.getByUserIdAndStorageId(20, 2))
                    .thenReturn(createUserStorageSource(true, Set.of(FileOperatorTypeEnum.DOWNLOAD.getValue())));

            HashMap<String, Boolean> result = service.getPermissionMapByUserIdAndStorageId(20, 2);

            assertEquals(FileOperatorTypeEnum.values().length, result.size());
            assertTrue(result.get(FileOperatorTypeEnum.DOWNLOAD.getValue()));
            assertFalse(result.get(FileOperatorTypeEnum.DELETE.getValue()));
        }

        @Test
        @DisplayName("用户或存储源为空时应返回全 false 权限映射")
        void getPermissionMapByUserIdAndStorageId_nullInput_shouldReturnAllFalse() {
            HashMap<String, Boolean> result = service.getPermissionMapByUserIdAndStorageId(null, 2);

            assertEquals(FileOperatorTypeEnum.values().length, result.size());
            assertFalse(result.get(FileOperatorTypeEnum.DOWNLOAD.getValue()));
        }

    }

    @Nested
    @DisplayName("events")
    class EventsTest {

        @Test
        @DisplayName("存储源删除事件应委托命令服务按存储源 ID 删除权限")
        void onStorageSourceDelete_shouldDelegateDeleteByStorageId() {
            StorageSource storageSource = new StorageSource();
            storageSource.setId(1);
            storageSource.setKey("local");
            storageSource.setName("本地");
            storageSource.setType(StorageTypeEnum.LOCAL);

            service.onStorageSourceDelete(new StorageSourceDeleteEvent(storageSource));

            verify(userStorageSourceCommandService).deleteByStorageId(1);
        }

        @Test
        @DisplayName("复制存储源时应复制权限并重置主键和存储源 ID")
        void onStorageSourceCopy_shouldCopyPermissionToNewStorage() {
            UserStorageSource source = createUserStorageSource(true, Set.of(FileOperatorTypeEnum.DOWNLOAD.getValue()));
            source.setId(99);
            source.setStorageSourceId(1);
            when(userStorageSourceMapper.selectByStorageId(1)).thenReturn(List.of(source));

            service.onStorageSourceCopy(new StorageSourceCopyEvent(1, 2));

            ArgumentCaptor<UserStorageSource> captor = ArgumentCaptor.forClass(UserStorageSource.class);
            verify(userStorageSourceMapper).insert(captor.capture());
            assertNull(captor.getValue().getId());
            assertEquals(2, captor.getValue().getStorageSourceId());
            assertEquals(source.getPermissions(), captor.getValue().getPermissions());
        }

        @Test
        @DisplayName("复制用户时应复制权限并重置主键和用户 ID")
        void onUserCopy_shouldCopyPermissionToNewUser() {
            UserStorageSource source = createUserStorageSource(true, Set.of(FileOperatorTypeEnum.DOWNLOAD.getValue()));
            source.setId(99);
            source.setUserId(1);
            when(userStorageSourceMapper.selectByUserId(1)).thenReturn(List.of(source));

            service.onUserCopy(new UserCopyEvent(1, 2));

            ArgumentCaptor<UserStorageSource> captor = ArgumentCaptor.forClass(UserStorageSource.class);
            verify(userStorageSourceMapper).insert(captor.capture());
            assertNull(captor.getValue().getId());
            assertEquals(2, captor.getValue().getUserId());
            assertEquals(source.getPermissions(), captor.getValue().getPermissions());
        }

        @Test
        @DisplayName("复制新用户模板时只固化目录，实际目录留到事务提交后创建")
        void onUserCopy_template_shouldResolvePathWithoutCreatingDirectory() {
            int storageId = -9187;
            UserStorageSource source = createUserStorageSource(true, Set.of());
            source.setUserId(UserConstant.NEW_USER_TEMPLATE_ID);
            source.setStorageSourceId(storageId);
            source.setRootPath("/users/${userId}_${username}");
            when(userStorageSourceMapper.selectByUserId(UserConstant.NEW_USER_TEMPLATE_ID)).thenReturn(List.of(source));
            User targetUser = new User();
            targetUser.setUsername("alice");
            when(userQueryService.getById(17)).thenReturn(targetUser);
            UserStorageRootPathResolver resolver = new UserStorageRootPathResolver();
            ReflectionTestUtils.setField(resolver, "userQueryService", userQueryService);
            ReflectionTestUtils.setField(service, "userStorageRootPathResolver", resolver);
            ReflectionTestUtils.setField(service, "userStorageRootPathNormalizer", new UserStorageRootPathNormalizer());
            AbstractBaseFileService<?> fileService = mock(AbstractBaseFileService.class);
            String storageKey = "user-copy-template";
            StorageSourceContextTestSupport.register(storageKey, storageId, fileService);
            try {
                service.onUserCopy(new UserCopyEvent(UserConstant.NEW_USER_TEMPLATE_ID, 17));
            } finally {
                StorageSourceContextTestSupport.unregister(storageKey, storageId);
            }

            ArgumentCaptor<UserStorageSource> captor = ArgumentCaptor.forClass(UserStorageSource.class);
            verify(userStorageSourceMapper).insert(captor.capture());
            assertEquals("/users/17_alice", captor.getValue().getRootPath());
            verifyNoInteractions(fileService);
        }

    }

    private void mockCurrentUser(Integer userId, boolean enabled) throws Exception {
        ReflectionTestUtils.setField(ZFileAuthUtil.class, "userQueryService", userQueryService);
        ShareAccessContext.setShareAccess("share", "/", userId);
        User user = new User();
        user.setId(userId);
        user.setEnable(enabled);
        when(userQueryService.getById(userId)).thenReturn(user);
    }

    private UserStorageSource createUserStorageSource(boolean enable, Set<String> permissions) {
        UserStorageSource userStorageSource = new UserStorageSource();
        userStorageSource.setEnable(enable);
        userStorageSource.setPermissions(permissions);
        return userStorageSource;
    }

}