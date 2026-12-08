package im.zhaojun.zfile.module.user.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import im.zhaojun.zfile.module.storage.cache.ZFileCacheManager;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.favorite.mapper.FileFavoriteMapper;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.sso.mapper.UserSsoBindingMapper;
import im.zhaojun.zfile.module.user.event.UserCopyEvent;
import im.zhaojun.zfile.module.user.event.UserDeleteEvent;
import im.zhaojun.zfile.module.user.mapper.AccountEmailCodeMapper;
import im.zhaojun.zfile.module.user.mapper.User2FAMapper;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.mapper.UserPasskeyMapper;
import im.zhaojun.zfile.module.user.mapper.UserPreferenceMapper;
import im.zhaojun.zfile.module.user.mapper.UserStorageSourceMapper;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import im.zhaojun.zfile.module.user.model.request.CopyUserRequest;
import im.zhaojun.zfile.module.user.model.request.SaveUserRequest;
import im.zhaojun.zfile.module.user.model.request.UpdateUserPwdRequest;
import im.zhaojun.zfile.module.user.util.PasswordVerifyUtils;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link UserCommandService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("UserCommandService 单元测试")
class UserCommandServiceTest {

    private static final BizException EXTERNALLY_MANAGED = new BizException(ErrorCode.BIZ_FORBIDDEN);

    private static final PasswordPolicyService.PreparedPassword PREPARED =
            new PasswordPolicyService.PreparedPassword("current-hash", "new-hash", new Date(), null);

    @Mock
    private UserMapper userMapper;

    @Mock
    private UserStorageSourceMapper userStorageSourceMapper;

    @Mock
    private UserSsoBindingMapper userSsoBindingMapper;

    @Mock
    private User2FAMapper user2FAMapper;

    @Mock
    private UserPasskeyMapper userPasskeyMapper;

    @Mock
    private UserPreferenceMapper userPreferenceMapper;

    @Mock
    private AccountEmailCodeMapper accountEmailCodeMapper;

    @Mock
    private FileFavoriteMapper fileFavoriteMapper;

    @Mock
    private UserStorageSourceCommandService userStorageSourceCommandService;

    @Mock
    private UserQueryService userQueryService;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @Mock
    private ZFileCacheManager zfileCacheManager;

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private PasswordPolicyService passwordPolicyService;

    @Mock
    private UserAccountIdentifierService userAccountIdentifierService;

    @Mock
    private User2FAService user2FAService;

    @Mock
    private ExternalAccountPolicy externalAccountPolicy;

    @Mock
    private UserLicensePolicy userLicensePolicy;

    @Spy
    private UserStorageRootPathNormalizer userStorageRootPathNormalizer;

    @InjectMocks
    private UserCommandService userCommandService;

    @BeforeAll
    static void initLambdaCache() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), User.class);
    }

    @Nested
    @DisplayName("saveOrUpdate")
    class SaveOrUpdateTest {

        @Test
        @DisplayName("用户名重复时应抛出业务异常")
        void saveOrUpdate_duplicateUsername_shouldThrowBizException() {
            SaveUserRequest request = new SaveUserRequest();
            request.setId(1);
            request.setUsername("demo");

            doThrow(new BizException(ErrorCode.BIZ_USER_EXIST))
                    .when(userAccountIdentifierService).validateAvailable("demo", null, 1);

            BizException exception = assertThrows(BizException.class,
                    () -> userCommandService.saveOrUpdate(request, null));

            assertEquals(ErrorCode.BIZ_USER_EXIST.getCode(), exception.getCode());
            verifyNoInteractions(userStorageSourceCommandService);
        }

        @Test
        @DisplayName("保存管理员资料时应同步登录后跳转地址")
        void saveOrUpdate_adminRedirectPresent_shouldUpdateSystemConfig() {
            SaveUserRequest request = new SaveUserRequest();
            request.setId(UserConstant.ADMIN_ID);
            request.setUsername("admin");
            request.setNickname("管理员");
            request.setAdminLoginRedirect("/admin/storage");

            userCommandService.saveOrUpdate(request, null);

            ArgumentCaptor<SystemConfigDTO> configCaptor = ArgumentCaptor.forClass(SystemConfigDTO.class);
            verify(systemConfigService).updateSystemConfig(configCaptor.capture());
            assertEquals("/admin/storage", configCaptor.getValue().getAdminLoginRedirect());
        }

        @Test
        @DisplayName("保存非管理员资料时不应同步登录后跳转地址")
        void saveOrUpdate_nonAdminRedirectPresent_shouldNotUpdateSystemConfig() {
            SaveUserRequest request = new SaveUserRequest();
            request.setId(3);
            request.setUsername("demo");
            request.setNickname("演示用户");
            request.setAdminLoginRedirect("/admin/storage");

            userCommandService.saveOrUpdate(request, null);

            verify(systemConfigService, never()).updateSystemConfig(any());
        }

        @Test
        @DisplayName("保存用户时应校验并规范化存储源授权根目录")
        void saveOrUpdate_storageRootPath_shouldNormalize() {
            SaveUserRequest request = new SaveUserRequest();
            request.setId(3);
            request.setUsername("demo");
            UserStorageSource row = new UserStorageSource();
            row.setStorageSourceId(10);
            row.setRootPath(" /team//docs/ ");
            request.setUserStorageSourceList(List.of(row));

            userCommandService.saveOrUpdate(request, null);

            ArgumentCaptor<List<UserStorageSource>> rowsCaptor = ArgumentCaptor.forClass(List.class);
            verify(userStorageSourceCommandService).syncByUserId(eq(3), rowsCaptor.capture());
            assertEquals("/team/docs", rowsCaptor.getValue().get(0).getRootPath());
        }

        @Test
        @DisplayName("设置密码时载入当前密码，按准备时读到的密码确认未被修改后写入")
        void saveOrUpdate_preparedPassword_shouldApplyAgainstCurrentPassword() {
            User oldUser = new User();
            oldUser.setId(3);
            oldUser.setUsername("demo");
            oldUser.setPassword("current-hash");
            when(userMapper.selectById(3)).thenReturn(oldUser);
            SaveUserRequest request = new SaveUserRequest();
            request.setId(3);
            request.setUsername("demo");
            request.setPassword("new-password");

            userCommandService.saveOrUpdate(request, PREPARED);

            ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
            verify(passwordPolicyService).apply(userCaptor.capture(), eq(PREPARED));
            assertEquals("current-hash", userCaptor.getValue().getPassword());
            verify(userMapper).updateById(userCaptor.getValue());
        }

        @Test
        @DisplayName("新建用户时先写入用户，再按生成的用户 ID 同步存储源授权")
        void saveOrUpdate_newUser_shouldSyncPermissionsWithGeneratedId() {
            SaveUserRequest request = new SaveUserRequest();
            request.setUsername("demo");
            UserStorageSource row = new UserStorageSource();
            row.setStorageSourceId(10);
            row.setRootPath("/");
            request.setUserStorageSourceList(List.of(row));
            when(userMapper.insert(any(User.class))).thenAnswer(invocation -> {
                invocation.<User>getArgument(0).setId(42);
                return 1;
            });

            User saved = userCommandService.saveOrUpdate(request, null);

            assertEquals(42, saved.getId());
            verify(userStorageSourceCommandService).syncByUserId(42, List.of(row));
        }

    }

    @Nested
    @DisplayName("requirePasswordSettable")
    class RequirePasswordSettableTest {

        @Test
        @DisplayName("匿名用户不能设置本地密码，且不询问外部目录")
        void requirePasswordSettable_anonymous_rejected() {
            BizException exception = assertThrows(BizException.class,
                    () -> userCommandService.requirePasswordSettable(UserConstant.ANONYMOUS_ID));

            assertEquals(ErrorCode.BIZ_ANONYMOUS_USER_PASSWORD_FORBIDDEN.getCode(), exception.getCode());
            verifyNoInteractions(externalAccountPolicy);
        }

        @Test
        @DisplayName("外部目录不允许设置密码时拒绝")
        void requirePasswordSettable_externallyRestricted_rejected() {
            doThrow(EXTERNALLY_MANAGED).when(externalAccountPolicy).requirePasswordSettable(10);

            BizException exception = assertThrows(BizException.class,
                    () -> userCommandService.requirePasswordSettable(10));

            assertSame(EXTERNALLY_MANAGED, exception);
        }

    }

    @Nested
    @DisplayName("updateUserEnable")
    class UpdateUserEnableTest {

        @Test
        @DisplayName("启用用户时应记录用户名与启用文案审计")
        void updateUserEnable_enable_shouldRecordEnableAuditWithUsername() {
            User user = new User();
            user.setId(7);
            user.setUsername("demo");
            user.setEnable(false);
            when(userMapper.selectById(7)).thenReturn(user);
            when(userQueryService.getById(7)).thenReturn(user);

            userCommandService.updateUserEnable(7, true);

            verify(userMapper).updateById(any(User.class));
            verify(auditLogService).success(AuditLogActionEnum.USER_UPDATE, "USER", 7, "demo", "启用用户",
                    Map.of("changedFields", List.of("enable"),
                            "changes", List.of(Map.of(
                                    "field", "enable", "oldValue", false, "newValue", true))));
        }

        @Test
        @DisplayName("禁用用户时应记录用户名与禁用文案审计")
        void updateUserEnable_disable_shouldRecordDisableAuditWithUsername() {
            User user = new User();
            user.setId(7);
            user.setUsername("demo");
            user.setEnable(true);
            when(userMapper.selectById(7)).thenReturn(user);
            when(userQueryService.getById(7)).thenReturn(user);

            userCommandService.updateUserEnable(7, false);

            verify(userMapper).updateById(any(User.class));
            verify(auditLogService).success(AuditLogActionEnum.USER_UPDATE, "USER", 7, "demo", "禁用用户",
                    Map.of("changedFields", List.of("enable"),
                            "changes", List.of(Map.of(
                                    "field", "enable", "oldValue", true, "newValue", false))));
        }

    }

    @Nested
    @DisplayName("updatePasswordById")
    class UpdateUserNameAndPwdByIdTest {

        @Test
        @DisplayName("旧密码错误时应抛出业务异常")
        void updatePasswordById_wrongOldPassword_shouldThrowBizException() {
            User user = new User();
            user.setId(10);
            user.setUsername("demo");
            user.setPassword(PasswordVerifyUtils.hash("correct-old"));
            user.setSalt(PasswordVerifyUtils.NO_SALT);
            when(userMapper.selectById(10)).thenReturn(user);

            UpdateUserPwdRequest request = new UpdateUserPwdRequest();
            request.setOldPassword("wrong-old");
            request.setNewPassword("new-password");
            request.setConfirmPassword("new-password");

            BizException exception = assertThrows(BizException.class,
                    () -> userCommandService.updatePasswordById(10, request));

            assertEquals(ErrorCode.BIZ_OLD_PASSWORD_ERROR.getCode(), exception.getCode());
            verifyNoInteractions(passwordPolicyService);
            verify(userMapper, never()).update(any(), any());
            verify(auditLogService, never()).success(any(), any(), any(), any(), any(), any());
        }

        @Test
        @DisplayName("修改密码成功时应写入用户更新审计且不记录密码明文")
        void updatePasswordById_success_shouldRecordAuditLog() {
            User user = new User();
            user.setId(10);
            user.setUsername("demo");
            user.setPassword(PasswordVerifyUtils.hash("old-password"));
            user.setSalt(PasswordVerifyUtils.NO_SALT);
            when(userMapper.selectById(10)).thenReturn(user);

            UpdateUserPwdRequest request = new UpdateUserPwdRequest();
            request.setOldPassword("old-password");
            request.setNewPassword("new-password");
            request.setConfirmPassword("new-password");

            when(passwordPolicyService.prepare(user, "new-password")).thenReturn(PREPARED);
            when(userMapper.update(isNull(), any())).thenReturn(1);

            userCommandService.updatePasswordById(10, request);

            verify(auditLogService).success(eq(AuditLogActionEnum.USER_UPDATE), eq("USER"), eq(10), eq("demo"),
                    eq("更新用户登录信息"), eq(Map.of(
                            "changedFields", List.of("password"),
                            "changes", List.of(Map.of(
                                    "field", "password", "oldValue", "***", "newValue", "***")))));
        }

        @Test
        @DisplayName("匿名用户不允许修改密码")
        void updatePasswordById_anonymous_shouldThrowBizException() {
            User user = new User();
            user.setId(UserConstant.ANONYMOUS_ID);
            user.setUsername("guest");
            when(userMapper.selectById(UserConstant.ANONYMOUS_ID)).thenReturn(user);

            UpdateUserPwdRequest request = new UpdateUserPwdRequest();
            request.setOldPassword("old-password");
            request.setNewPassword("new-password");
            request.setConfirmPassword("new-password");

            BizException exception = assertThrows(BizException.class,
                    () -> userCommandService.updatePasswordById(UserConstant.ANONYMOUS_ID, request));

            assertEquals(ErrorCode.BIZ_ANONYMOUS_USER_PASSWORD_FORBIDDEN.getCode(), exception.getCode());
            verify(userMapper, never()).update(any(), any());
            verify(auditLogService, never()).success(any(), any(), any(), any(), any(), any());
        }

    }

    @Nested
    @DisplayName("管理员登录信息重置")
    class AdminLoginInfoResetTest {

        private void reset() {
            userCommandService.rescueResetAdmin("admin", "new-hash");
        }

        private User stubAdmin() {
            SystemConfigDTO config = new SystemConfigDTO();
            config.setInstalled(true);
            when(systemConfigService.getSystemConfig()).thenReturn(config);
            User admin = new User();
            admin.setId(UserConstant.ADMIN_ID);
            admin.setUsername("old-admin");
            when(userMapper.selectById(UserConstant.ADMIN_ID)).thenReturn(admin);
            return admin;
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(booleans = false)
        @DisplayName("未初始化或初始化状态缺失时拒绝重置且不修改用户及认证配置")
        void reset_notInstalled_shouldRejectWithoutSideEffects(Boolean installed) {
            SystemConfigDTO config = new SystemConfigDTO();
            config.setInstalled(installed);
            when(systemConfigService.getSystemConfig()).thenReturn(config);

            BizException exception = assertThrows(BizException.class, this::reset);

            assertEquals(ErrorCode.BIZ_SYSTEM_NOT_INIT.getCode(), exception.getCode());
            assertEquals("系统尚未初始化，请先在网页完成系统初始化", exception.getMessage());
            verifyNoInteractions(userMapper, userAccountIdentifierService, passwordPolicyService,
                    user2FAService, auditLogService);
        }

        @Test
        @DisplayName("重置成功时应写入用户更新审计且不记录密码明文")
        void reset_success_shouldRecordAuditLog() {
            User admin = stubAdmin();

            reset();

            verify(userMapper).updateById(admin);
            verify(user2FAService).disable(UserConstant.ADMIN_ID);
            verify(auditLogService).success(eq(AuditLogActionEnum.USER_UPDATE), eq("USER"),
                    eq(UserConstant.ADMIN_ID), eq("admin"), eq("救援重置管理员登录信息(CLI)"),
                    eq(Map.of("changedFields", List.of("username", "password"),
                            "changes", List.of(
                                    Map.of("field", "username", "oldValue", "old-admin", "newValue", "admin"),
                                    Map.of("field", "password", "oldValue", "***", "newValue", "***")))));
        }

        @Test
        @DisplayName("新用户名已被其他账号使用时拒绝重置，不修改管理员也不写入审计")
        void reset_usernameUnavailable_shouldRejectWithoutUpdate() {
            User admin = stubAdmin();
            admin.setEmail("admin@example.com");
            BizException unavailable = new BizException(ErrorCode.BIZ_REGISTRATION_USERNAME_EXIST);
            doThrow(unavailable).when(userAccountIdentifierService)
                    .validateAvailable("admin", "admin@example.com", UserConstant.ADMIN_ID);

            BizException exception = assertThrows(BizException.class, this::reset);

            assertSame(unavailable, exception);
            assertEquals("old-admin", admin.getUsername());
            verify(userMapper, never()).updateById(any(User.class));
            verifyNoInteractions(passwordPolicyService, user2FAService, auditLogService);
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("管理员用户不存在时初始化和救援重置均拒绝且不修改数据")
        void initOrRescue_adminMissing_shouldReject(boolean rescue) {
            if (rescue) {
                SystemConfigDTO config = new SystemConfigDTO();
                config.setInstalled(true);
                when(systemConfigService.getSystemConfig()).thenReturn(config);
            }
            when(userMapper.selectById(UserConstant.ADMIN_ID)).thenReturn(null);

            BizException exception = assertThrows(BizException.class, () -> {
                if (rescue) {
                    userCommandService.rescueResetAdmin("admin", "new-hash");
                } else {
                    userCommandService.initAdminUser("admin", PREPARED);
                }
            });

            assertEquals("系统异常，管理员用户不存在，请检测数据库或重建数据库。", exception.getMessage());
            verify(userMapper, never()).updateById(any(User.class));
            verifyNoInteractions(userAccountIdentifierService, passwordPolicyService, user2FAService, auditLogService);
        }

        @Test
        @DisplayName("救援重置写入事务外计算的哈希，不经过密码策略")
        void rescueResetAdmin_success_shouldStoreHashWithoutPasswordPolicy() {
            User admin = stubAdmin();

            reset();

            assertEquals("admin", admin.getUsername());
            assertEquals("new-hash", admin.getPassword());
            assertEquals(PasswordVerifyUtils.NO_SALT, admin.getSalt());
            assertNotNull(admin.getPasswordUpdateTime());
            verifyNoInteractions(passwordPolicyService);
        }

    }

    @Nested
    @DisplayName("deleteById")
    class DeleteByIdTest {

        @Test
        @DisplayName("删除内置用户时应抛出业务异常")
        void deleteById_builtinUser_shouldThrowBizException() {
            User adminUser = new User();
            adminUser.setId(UserConstant.ADMIN_ID);
            adminUser.setUsername("admin");
            when(userMapper.selectById(UserConstant.ADMIN_ID)).thenReturn(adminUser);

            BizException exception = assertThrows(BizException.class,
                    () -> userCommandService.deleteById(UserConstant.ADMIN_ID));

            assertEquals(ErrorCode.BIZ_DELETE_BUILT_IN_USER.getCode(), exception.getCode());
            verify(userMapper, never()).deleteById(UserConstant.ADMIN_ID);
            verify(userStorageSourceMapper, never()).deleteByUserId(UserConstant.ADMIN_ID);
            verify(userSsoBindingMapper, never()).delete(any());
            verify(applicationEventPublisher, never()).publishEvent(any());
            verify(zfileCacheManager, never()).clearUserEnableStorageSourceCache(UserConstant.ADMIN_ID);
        }

        @Test
        @DisplayName("删除用户时应先清理关联数据再发布删除事件")
        void deleteById_success_shouldDeleteRelationsAndPublishEvent() {
            User user = new User();
            user.setId(10);
            user.setUsername("demo");
            when(userMapper.selectById(10)).thenReturn(user);

            userCommandService.deleteById(10);

            verify(userMapper).deleteById(10);
            verify(userStorageSourceMapper).deleteByUserId(10);
            verify(userSsoBindingMapper).delete(any());
            ArgumentCaptor<UserDeleteEvent> eventCaptor = ArgumentCaptor.forClass(UserDeleteEvent.class);
            verify(applicationEventPublisher).publishEvent(eventCaptor.capture());
            assertEquals(10, eventCaptor.getValue().getId());
            assertEquals("demo", eventCaptor.getValue().getUsername());
            verify(zfileCacheManager).clearUserEnableStorageSourceCache(10);
            verify(auditLogService).success(AuditLogActionEnum.USER_DELETE, "USER", 10, "demo", "删除用户");
        }

    }

    @Nested
    @DisplayName("copy")
    class CopyTest {

        @Test
        @DisplayName("目标用户名已存在时应抛出业务异常")
        void copy_existingTargetUsername_shouldThrowBizException() {
            CopyUserRequest request = new CopyUserRequest();
            request.setFromId(1);
            request.setToUsername("target-user");
            request.setToNickname("目标用户");

            doThrow(new BizException(ErrorCode.BIZ_USER_EXIST))
                    .when(userAccountIdentifierService).validateAvailable("target-user", null, null);

            BizException exception = assertThrows(BizException.class,
                    () -> userCommandService.copy(request, null));

            assertEquals(ErrorCode.BIZ_USER_EXIST.getCode(), exception.getCode());
            verify(userMapper, never()).insert(any(User.class));
        }

        @Test
        @DisplayName("复制成功时应发布复制事件")
        void copy_success_shouldPublishUserCopyEvent() {
            User sourceUser = new User();
            sourceUser.setId(1);
            sourceUser.setUsername("source-user");
            sourceUser.setNickname("源用户");
            sourceUser.setEmail("source@example.com");
            sourceUser.setEmailVerified(true);
            sourceUser.setPassword("old-password");
            sourceUser.setSalt("old-salt");
            sourceUser.setEnable(true);

            CopyUserRequest request = new CopyUserRequest();
            request.setFromId(1);
            request.setToUsername("target-user");
            request.setToNickname("目标用户");
            request.setToPassword("new-password");

            when(userQueryService.getById(1)).thenReturn(sourceUser);
            when(userMapper.selectById(1)).thenReturn(sourceUser);
            stubInsert(11);

            Integer newUserId = userCommandService.copy(request, PREPARED);

            assertEquals(11, newUserId);

            ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
            verify(userMapper).insert(userCaptor.capture());
            verify(passwordPolicyService).apply(userCaptor.getValue(), PREPARED);
            assertNull(userCaptor.getValue().getPassword());
            assertNull(userCaptor.getValue().getSalt());
            assertEquals("target-user", userCaptor.getValue().getUsername());
            assertEquals("目标用户", userCaptor.getValue().getNickname());
            assertEquals(true, userCaptor.getValue().getEnable());
            assertNull(userCaptor.getValue().getEmail());
            assertEquals(false, userCaptor.getValue().getEmailVerified());

            ArgumentCaptor<Object> eventCaptor = ArgumentCaptor.forClass(Object.class);
            verify(applicationEventPublisher).publishEvent(eventCaptor.capture());
            UserCopyEvent event = assertInstanceOf(UserCopyEvent.class, eventCaptor.getValue());
            assertEquals(1, event.getFromId());
            assertEquals(11, event.getNewId());
        }

        @Test
        @DisplayName("未指定新密码时新用户沿用源用户的密码")
        void copy_withoutNewPassword_keepsSourcePassword() {
            User sourceUser = new User();
            sourceUser.setId(1);
            sourceUser.setPassword("old-password");
            sourceUser.setSalt("old-salt");
            CopyUserRequest request = new CopyUserRequest();
            request.setFromId(1);
            request.setToUsername("target-user");
            when(userQueryService.getById(1)).thenReturn(sourceUser);
            when(userMapper.selectById(1)).thenReturn(sourceUser);
            stubInsert(11);

            userCommandService.copy(request, null);

            ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
            verify(userMapper).insert(userCaptor.capture());
            assertEquals("old-password", userCaptor.getValue().getPassword());
            assertEquals("old-salt", userCaptor.getValue().getSalt());
            verifyNoInteractions(passwordPolicyService);
        }

    }

    @Nested
    @DisplayName("insertFromTemplate")
    class InsertFromTemplateTest {

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("新用户的启用状态和默认权限取自模板，写入后发布以模板为来源的复制事件")
        void insertFromTemplate_copiesEnableAndPermissionsFromTemplate(boolean templateEnabled) {
            User template = new User();
            template.setEnable(templateEnabled);
            template.setDefaultPermissions(Set.of("read", "download"));
            when(userMapper.selectById(UserConstant.NEW_USER_TEMPLATE_ID)).thenReturn(template);
            stubInsert(12);
            User account = new User();
            account.setUsername("new-user");

            User saved = userCommandService.insertFromTemplate(UserConstant.NEW_USER_TEMPLATE_ID, account);

            assertEquals(12, saved.getId());
            assertEquals(templateEnabled, saved.getEnable());
            assertEquals(Set.of("read", "download"), saved.getDefaultPermissions());
            assertNotNull(saved.getCreateTime());
            ArgumentCaptor<Object> eventCaptor = ArgumentCaptor.forClass(Object.class);
            verify(applicationEventPublisher).publishEvent(eventCaptor.capture());
            UserCopyEvent event = assertInstanceOf(UserCopyEvent.class, eventCaptor.getValue());
            assertEquals(UserConstant.NEW_USER_TEMPLATE_ID, event.getFromId());
            assertEquals(12, event.getNewId());
        }

        @Test
        @DisplayName("模板用户不存在时报用户不存在且不写入")
        void insertFromTemplate_templateMissing_rejected() {
            BizException exception = assertThrows(BizException.class,
                    () -> userCommandService.insertFromTemplate(UserConstant.NEW_USER_TEMPLATE_ID, new User()));

            assertEquals(ErrorCode.BIZ_USER_NOT_EXIST.getCode(), exception.getCode());
            verify(userMapper, never()).insert(any(User.class));
            verifyNoInteractions(applicationEventPublisher);
        }

    }

    @Nested
    @DisplayName("createSsoJitUser")
    class CreateSsoJitUserTest {

        @Test
        @DisplayName("新用户模板停用时拒绝自动建号且不写入用户")
        void createSsoJitUser_templateDisabled_rejected() {
            User template = new User();
            template.setEnable(false);
            when(userMapper.selectById(UserConstant.NEW_USER_TEMPLATE_ID)).thenReturn(template);

            BizException exception = assertThrows(BizException.class,
                    () -> userCommandService.createSsoJitUser("demo", "Demo", null));

            assertEquals(ErrorCode.BIZ_SSO_JIT_DISABLED.getCode(), exception.getCode());
            verify(userMapper, never()).insert(any(User.class));
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("按新用户模板创建无本地密码的用户，待验证邮箱标准化保存")
        void createSsoJitUser_createsPasswordlessUserFromTemplate() {
            User template = new User();
            template.setEnable(true);
            when(userMapper.selectById(UserConstant.NEW_USER_TEMPLATE_ID)).thenReturn(template);
            when(userAccountIdentifierService.normalizeEmail(" Demo@Example.com ")).thenReturn("demo@example.com");
            stubInsert(13);

            Integer newUserId = userCommandService.createSsoJitUser("demo", "Demo", " Demo@Example.com ");

            assertEquals(13, newUserId);
            ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
            verify(userMapper).insert(userCaptor.capture());
            User saved = userCaptor.getValue();
            assertEquals("demo", saved.getUsername());
            assertEquals("demo@example.com", saved.getPendingEmail());
            assertNull(saved.getEmail());
            assertEquals(false, saved.getEmailVerified());
            assertNull(saved.getPassword());
            verify(auditLogService).success(AuditLogActionEnum.USER_CREATE, "USER", 13, "demo", "通过 SSO 自动创建用户");
        }

    }

    private void stubInsert(int newUserId) {
        doAnswer(invocation -> {
            invocation.<User>getArgument(0).setId(newUserId);
            return 1;
        }).when(userMapper).insert(any(User.class));
    }

}