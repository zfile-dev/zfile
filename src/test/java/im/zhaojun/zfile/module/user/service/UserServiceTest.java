package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.sso.mapper.UserSsoBindingMapper;
import im.zhaojun.zfile.module.storage.service.StorageSourceCapabilityService;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.mapper.UserPasskeyMapper;
import im.zhaojun.zfile.module.user.mapper.UserStorageSourceMapper;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.dto.UserStorageSourceDetailDTO;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.request.CopyUserRequest;
import im.zhaojun.zfile.module.user.model.request.QueryUserRequest;
import im.zhaojun.zfile.module.user.model.request.SaveUserRequest;
import im.zhaojun.zfile.module.user.model.request.UpdateUserPwdRequest;
import im.zhaojun.zfile.module.user.model.response.UserDetailResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link UserService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("UserService 单元测试")
class UserServiceTest {

    private static final PasswordPolicyService.PreparedPassword PREPARED =
            new PasswordPolicyService.PreparedPassword(null, "new-hash", new Date(), null);

    @Mock
    private UserMapper userMapper;

    @Mock
    private UserStorageSourceMapper userStorageSourceMapper;

    @Mock
    private UserPasskeyMapper userPasskeyMapper;

    @Mock
    private UserSsoBindingMapper userSsoBindingMapper;

    @Mock
    private StorageSourceCapabilityService storageSourceCapabilityService;

    @Mock
    private User2FAService user2FAService;

    @Mock
    private ExternalAccountPolicy externalAccountPolicy;

    @Mock
    private UserQueryService userQueryService;

    @Mock
    private UserCommandService userCommandService;

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private PasswordPolicyService passwordPolicyService;

    @Mock
    private UserRootDirectoryService userRootDirectoryService;

    @Mock
    private UserSessionService userSessionService;

    @Mock
    private UserLicensePolicy userLicensePolicy;

    @InjectMocks
    private UserService userService;

    @Nested
    @DisplayName("saveOrUpdate")
    class SaveOrUpdateTest {

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"  "})
        @DisplayName("未设置密码时不准备密码")
        void saveOrUpdate_blankPassword_shouldNotPreparePassword(String password) {
            SaveUserRequest request = saveRequest(3, password);

            userService.saveOrUpdate(request);

            verify(userCommandService).saveOrUpdate(request, null);
            verify(userCommandService, never()).requirePasswordSettable(3);
            verifyNoInteractions(passwordPolicyService, userSessionService);
        }

        @Test
        @DisplayName("修改已有用户密码时先确认允许设置密码，在事务外按当前用户准备新密码，保存后处理该用户会话")
        void saveOrUpdate_existingUserPassword_shouldPrepareAgainstCurrentUser() {
            SaveUserRequest request = saveRequest(3, "new-password");
            User current = new User();
            current.setId(3);
            when(userMapper.selectById(3)).thenReturn(current);
            when(passwordPolicyService.prepare(current, "new-password")).thenReturn(PREPARED);

            userService.saveOrUpdate(request);

            InOrder inOrder = inOrder(userCommandService, passwordPolicyService, userSessionService);
            inOrder.verify(userCommandService).requirePasswordSettable(3);
            inOrder.verify(passwordPolicyService).prepare(current, "new-password");
            inOrder.verify(userCommandService).saveOrUpdate(request, PREPARED);
            inOrder.verify(userSessionService).logoutAfterPasswordChange(3);
        }

        @Test
        @DisplayName("新建用户时按没有密码历史的新用户准备密码")
        void saveOrUpdate_newUserPassword_shouldPrepareForEmptyUser() {
            SaveUserRequest request = saveRequest(null, "new-password");
            when(passwordPolicyService.prepare(any(User.class), eq("new-password"))).thenReturn(PREPARED);

            userService.saveOrUpdate(request);

            ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
            verify(passwordPolicyService).prepare(userCaptor.capture(), eq("new-password"));
            assertNull(userCaptor.getValue().getPassword());
            assertNull(userCaptor.getValue().getPasswordHistory());
            verify(userCommandService).saveOrUpdate(request, PREPARED);
            verify(userLicensePolicy).checkCanCreateUser();
            verifyNoInteractions(userMapper, userSessionService);
        }

        @Test
        @DisplayName("新建用户超过配额上限时在准备密码和写事务前拒绝")
        void saveOrUpdate_newUserOverLimit_shouldRejectBeforePreparingPassword() {
            SaveUserRequest request = saveRequest(null, "new-password");
            BizException limitExceeded = new BizException(ErrorCode.BIZ_LICENSE_USER_LIMIT_EXCEEDED);
            doThrow(limitExceeded).when(userLicensePolicy).checkCanCreateUser();

            assertSame(limitExceeded, assertThrows(BizException.class, () -> userService.saveOrUpdate(request)));

            verifyNoInteractions(passwordPolicyService, userCommandService, userSessionService);
        }

        @Test
        @DisplayName("编辑已有用户时不校验用户数上限")
        void saveOrUpdate_existingUser_shouldSkipLicenseLimitCheck() {
            SaveUserRequest request = saveRequest(3, null);

            userService.saveOrUpdate(request);

            verify(userCommandService).saveOrUpdate(request, null);
            verifyNoInteractions(userLicensePolicy);
        }

        @Test
        @DisplayName("不允许设置密码的用户不准备密码也不保存")
        void saveOrUpdate_passwordForbidden_shouldRejectBeforePreparing() {
            SaveUserRequest request = saveRequest(UserConstant.ANONYMOUS_ID, "new-password");
            BizException forbidden = new BizException(ErrorCode.BIZ_ANONYMOUS_USER_PASSWORD_FORBIDDEN);
            doThrow(forbidden).when(userCommandService).requirePasswordSettable(UserConstant.ANONYMOUS_ID);

            assertSame(forbidden, assertThrows(BizException.class, () -> userService.saveOrUpdate(request)));

            verifyNoInteractions(passwordPolicyService, userSessionService);
            verify(userCommandService, never()).saveOrUpdate(eq(request), any());
        }

        @Test
        @DisplayName("修改本人密码成功后处理该用户会话，修改失败时不处理")
        void updatePasswordById_shouldHandleSessionsOnlyAfterSuccess() {
            UpdateUserPwdRequest request = new UpdateUserPwdRequest();

            userService.updatePasswordById(3, request);

            InOrder inOrder = inOrder(userCommandService, userSessionService);
            inOrder.verify(userCommandService).updatePasswordById(3, request);
            inOrder.verify(userSessionService).logoutAfterPasswordChange(3);

            BizException failure = new BizException(ErrorCode.BIZ_OLD_PASSWORD_ERROR);
            doThrow(failure).when(userCommandService).updatePasswordById(4, request);
            assertSame(failure, assertThrows(BizException.class, () -> userService.updatePasswordById(4, request)));
            verify(userSessionService, never()).logoutAfterPasswordChange(4);
        }

        private SaveUserRequest saveRequest(Integer id, String password) {
            SaveUserRequest request = new SaveUserRequest();
            request.setId(id);
            request.setUsername("demo");
            request.setPassword(password);
            return request;
        }

    }

    @Nested
    @DisplayName("copy")
    class CopyTest {

        @Test
        @DisplayName("指定新密码时在事务外按没有密码历史的新用户准备")
        void copy_withPassword_shouldPrepareForEmptyUser() {
            CopyUserRequest request = copyRequest("new-password");
            when(passwordPolicyService.prepare(any(User.class), eq("new-password"))).thenReturn(PREPARED);

            userService.copy(request);

            ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
            verify(passwordPolicyService).prepare(userCaptor.capture(), eq("new-password"));
            assertNull(userCaptor.getValue().getPassword());
            verify(userCommandService).copy(request, PREPARED);
        }

        @ParameterizedTest
        @NullAndEmptySource
        @DisplayName("未指定新密码时不准备密码")
        void copy_withoutPassword_shouldNotPreparePassword(String password) {
            CopyUserRequest request = copyRequest(password);

            userService.copy(request);

            verify(userCommandService).copy(request, null);
            verifyNoInteractions(passwordPolicyService);
        }

        @Test
        @DisplayName("从普通用户复制时不创建用户目录")
        void copy_fromRegularUser_shouldNotInitializeRootDirectories() {
            CopyUserRequest request = copyRequest(null);

            userService.copy(request);

            verify(userCommandService).copy(request, null);
            verifyNoInteractions(userRootDirectoryService);
        }

        @Test
        @DisplayName("从新用户模板复制时在事务提交后创建用户目录")
        void copy_fromTemplate_shouldInitializeRootDirectoriesAfterTransaction() {
            CopyUserRequest request = copyRequest(null);
            request.setFromId(UserConstant.NEW_USER_TEMPLATE_ID);
            when(userCommandService.copy(request, null)).thenReturn(21);

            userService.copy(request);

            InOrder inOrder = inOrder(userLicensePolicy, userCommandService, userRootDirectoryService);
            inOrder.verify(userLicensePolicy).checkCanCreateUser();
            inOrder.verify(userCommandService).copy(request, null);
            inOrder.verify(userRootDirectoryService).initializeTemplateRootDirectories(21);
        }

        @Test
        @DisplayName("复制用户超过配额上限时在准备密码和写事务前拒绝")
        void copy_overLimit_shouldRejectBeforePreparingPassword() {
            CopyUserRequest request = copyRequest("new-password");
            BizException limitExceeded = new BizException(ErrorCode.BIZ_LICENSE_USER_LIMIT_EXCEEDED);
            doThrow(limitExceeded).when(userLicensePolicy).checkCanCreateUser();

            assertSame(limitExceeded, assertThrows(BizException.class, () -> userService.copy(request)));

            verifyNoInteractions(passwordPolicyService, userCommandService, userRootDirectoryService);
        }

        private CopyUserRequest copyRequest(String password) {
            CopyUserRequest request = new CopyUserRequest();
            request.setFromId(1);
            request.setToUsername("target-user");
            request.setToPassword(password);
            return request;
        }

    }

    @Nested
    @DisplayName("getByUsername")
    class GetByUsernameTest {

        @Test
        @DisplayName("用户名不存在时应返回 null")
        void getByUsername_idMissing_shouldReturnNull() {
            when(userQueryService.getIdByUsername("missing")).thenReturn(null);

            User result = userService.getByUsername("missing");

            assertNull(result);
        }

        @Test
        @DisplayName("用户名存在时应根据 ID 继续查询用户")
        void getByUsername_existingId_shouldReturnUser() {
            User user = createUser(10, "demo", "演示用户");
            when(userQueryService.getIdByUsername("demo")).thenReturn(10);
            when(userQueryService.getById(10)).thenReturn(user);

            User result = userService.getByUsername("demo");

            assertEquals(10, result.getId());
            assertEquals("demo", result.getUsername());
        }

    }

    @Nested
    @DisplayName("getUserDetailById")
    class GetUserDetailByIdTest {

        @Test
        @DisplayName("用户不存在时应抛出业务异常")
        void getUserDetailById_userNotExist_shouldThrowBizException() {
            when(userQueryService.getById(99)).thenReturn(null);

            BizException exception = assertThrows(BizException.class,
                    () -> userService.getUserDetailById(99));

            assertEquals(ErrorCode.BIZ_USER_NOT_EXIST.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("管理员详情应包含登录后跳转地址")
        void getUserDetailById_adminUser_shouldReturnAdminLoginRedirect() {
            User user = createUser(1, "admin", "管理员");
            SystemConfigDTO systemConfig = new SystemConfigDTO();
            systemConfig.setAdminLoginRedirect("/admin/storage");

            when(userQueryService.getById(1)).thenReturn(user);
            when(systemConfigService.getSystemConfig()).thenReturn(systemConfig);

            UserDetailResponse result = userService.getUserDetailById(1);

            assertEquals("/admin/storage", result.getAdminLoginRedirect());
        }

        @Test
        @DisplayName("用户详情应补齐存储源能力配置、2FA、通行密钥与 SSO 绑定数量")
        void getUserDetailById_shouldFillSecurityAndCapabilityInfo() {
            User user = createUser(20, "demo", "演示用户");
            UserStorageSourceDetailDTO detail = UserStorageSourceDetailDTO.builder()
                    .storageSourceId(3)
                    .build();
            when(userQueryService.getById(20)).thenReturn(user);
            when(userStorageSourceMapper.getDTOListByUserId(20)).thenReturn(List.of(detail));
            when(storageSourceCapabilityService.isProxyDownloadLimitConfigurable(3)).thenReturn(true);
            when(storageSourceCapabilityService.isProxyUploadLimitConfigurable(3)).thenReturn(false);
            when(user2FAService.isEnabled(20)).thenReturn(true);
            when(userPasskeyMapper.countByUserId(20)).thenReturn(2);
            when(userSsoBindingMapper.countByUserId(20)).thenReturn(1);

            UserDetailResponse result = userService.getUserDetailById(20);

            assertEquals("demo", result.getUsername());
            assertTrue(result.getTwoFaEnabled());
            assertEquals(2, result.getPasskeyCount());
            assertEquals(1, result.getSsoBindingCount());
            assertTrue(result.getUserStorageSourceList().get(0).getProxyDownloadLimitConfigurable());
            assertFalse(result.getUserStorageSourceList().get(0).getProxyUploadLimitConfigurable());
            assertNull(result.getAdminLoginRedirect());
            verify(externalAccountPolicy).fillUserDetail(result);
        }

    }

    @Nested
    @DisplayName("listUserDetail")
    class ListUserDetailTest {

        @Test
        @DisplayName("隐藏未启用存储源时应过滤禁用项")
        void listUserDetail_hideDisabledStorage_shouldFilterDisabledStorage() {
            User user = createUser(10, "demo", "演示用户");

            when(userMapper.selectList(any())).thenReturn(List.of(user));
            when(userStorageSourceMapper.getDTOListByUserId(10)).thenReturn(new ArrayList<>(List.of(
                    createStorageDetail(true, "启用存储源"),
                    createStorageDetail(false, "禁用存储源")
            )));

            QueryUserRequest request = new QueryUserRequest();
            request.setHideDisabledStorage(true);
            List<UserDetailResponse> result = userService.listUserDetail(request);

            assertEquals(1, result.size());
            assertEquals(1, result.get(0).getUserStorageSourceList().size());
            assertEquals("启用存储源", result.get(0).getUserStorageSourceList().get(0).getStorageSourceName());
        }

    }

    @Nested
    @DisplayName("mapByIds")
    class MapByIdsTest {

        @Test
        @DisplayName("去重并忽略 null 后按 ID 批量查询，返回以用户 ID 为键的映射")
        void mapByIds_deduplicatesAndMapsById() {
            User first = createUser(1, "alice", "Alice");
            User second = createUser(2, "bob", "Bob");
            when(userMapper.selectByIds(Set.of(1, 2))).thenReturn(List.of(first, second));

            Map<Integer, User> result = userService.mapByIds(Arrays.asList(1, null, 2, 1));

            assertEquals(Map.of(1, first, 2, second), result);
        }

        @Test
        @DisplayName("没有有效 ID 时返回空映射且不查询数据库")
        void mapByIds_withoutIds_skipsQuery() {
            Map<Integer, User> result = userService.mapByIds(Arrays.asList(null, null));

            assertTrue(result.isEmpty());
            verifyNoInteractions(userMapper);
        }

    }

    private User createUser(Integer id, String username, String nickname) {
        User user = new User();
        user.setId(id);
        user.setUsername(username);
        user.setNickname(nickname);
        user.setEnable(true);
        return user;
    }

    private UserStorageSourceDetailDTO createStorageDetail(boolean enable, String storageSourceName) {
        return UserStorageSourceDetailDTO.builder()
                .enable(enable)
                .storageSourceName(storageSourceName)
                .build();
    }

}