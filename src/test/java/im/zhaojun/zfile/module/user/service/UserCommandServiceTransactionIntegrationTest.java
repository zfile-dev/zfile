package im.zhaojun.zfile.module.user.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.favorite.mapper.FileFavoriteMapper;
import im.zhaojun.zfile.module.favorite.model.entity.FileFavorite;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.sso.mapper.UserSsoBindingMapper;
import im.zhaojun.zfile.module.storage.cache.ZFileCacheManager;
import im.zhaojun.zfile.module.user.event.UserDeleteEvent;
import im.zhaojun.zfile.module.user.mapper.AccountEmailCodeMapper;
import im.zhaojun.zfile.module.user.mapper.User2FAMapper;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.mapper.UserPasskeyMapper;
import im.zhaojun.zfile.module.user.mapper.UserPreferenceMapper;
import im.zhaojun.zfile.module.user.model.entity.AccountEmailCode;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.entity.User2FA;
import im.zhaojun.zfile.module.user.model.entity.UserPasskey;
import im.zhaojun.zfile.module.user.model.entity.UserPreference;
import im.zhaojun.zfile.module.user.model.enums.AccountEmailCodePurpose;
import im.zhaojun.zfile.module.user.model.request.CopyUserRequest;
import im.zhaojun.zfile.module.user.model.request.SaveUserRequest;
import im.zhaojun.zfile.module.user.model.request.UpdateUserPwdRequest;
import im.zhaojun.zfile.module.user.util.PasswordVerifyUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link UserCommandService} 数据库写入集成测试。
 *
 * @author zhaojun
 */
@SpringBootTest(
        classes = UserCommandServiceTransactionIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@DisplayName("UserCommandService 数据库写入集成测试")
class UserCommandServiceTransactionIntegrationTest {

    private static final Integer TEST_USER_ID = 99001;

    private static final Integer DELETED_USER_ID = 99002;

    private static final String LEGACY_HASH = "ce69cfe80a9945f9ab0b792bd0b93efd";

    private static final String LEGACY_SALT = "0123456789abcdef0123456789abcdef";

    @Autowired
    private UserCommandService userCommandService;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private User2FAMapper user2FAMapper;

    @Autowired
    private UserPasskeyMapper userPasskeyMapper;

    @Autowired
    private UserPreferenceMapper userPreferenceMapper;

    @Autowired
    private AccountEmailCodeMapper accountEmailCodeMapper;

    @Autowired
    private FileFavoriteMapper fileFavoriteMapper;

    @Autowired
    private FailingUserDeleteListener failingUserDeleteListener;

    @MockitoBean
    private UserSsoBindingMapper userSsoBindingMapper;

    @MockitoBean
    private UserStorageSourceCommandService userStorageSourceCommandService;

    @MockitoBean
    private UserQueryService userQueryService;

    @MockitoBean
    private ZFileCacheManager zfileCacheManager;

    @MockitoBean
    private SystemConfigService systemConfigService;

    @MockitoBean
    private AuditLogService auditLogService;

    @MockitoBean
    private PasswordPolicyService passwordPolicyService;

    @MockitoBean
    private UserAccountIdentifierService userAccountIdentifierService;

    @MockitoBean
    private User2FAService user2FAService;

    @MockitoBean
    private UserStorageRootPathNormalizer userStorageRootPathNormalizer;

    @MockitoBean
    private ExternalAccountPolicy externalAccountPolicy;

    @BeforeEach
    void setUp() {
        userMapper.deleteById(TEST_USER_ID);
        failingUserDeleteListener.reset();

        User user = new User();
        user.setId(TEST_USER_ID);
        user.setUsername("transaction-user");
        user.setEnable(true);
        user.setPassword(LEGACY_HASH);
        user.setSalt(LEGACY_SALT);
        userMapper.insert(user);
    }

    @AfterEach
    void tearDown() {
        userMapper.deleteById(TEST_USER_ID);
        failingUserDeleteListener.reset();
    }

    @Test
    @DisplayName("删除事件监听器失败时应回滚用户删除且不清理缓存、不记录成功审计")
    void deleteById_listenerFailure_shouldRollbackUserDeletion() {
        assertThrows(IllegalStateException.class, () -> userCommandService.deleteById(TEST_USER_ID));

        assertTrue(failingUserDeleteListener.isTransactionActive());
        assertNotNull(userMapper.selectById(TEST_USER_ID));
        verify(zfileCacheManager, never()).clearUserEnableStorageSourceCache(TEST_USER_ID);
        verify(auditLogService, never()).success(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("删除用户时清理其双因素认证密钥、通行密钥、个人偏好、账号邮箱验证码和收藏，保留其他用户的数据")
    void deleteById_shouldDeleteDataOwnedByThatUserOnly() {
        insertUser(DELETED_USER_ID, "deleted-user");
        insertUserOwnedData(DELETED_USER_ID);
        insertUserOwnedData(TEST_USER_ID);
        try {
            userCommandService.deleteById(DELETED_USER_ID);

            assertEquals(List.of(0L, 0L, 0L, 0L, 0L), countUserOwnedData(DELETED_USER_ID));
            assertEquals(List.of(1L, 1L, 1L, 1L, 1L), countUserOwnedData(TEST_USER_ID));
        } finally {
            userMapper.deleteById(DELETED_USER_ID);
            deleteUserOwnedData(DELETED_USER_ID);
            deleteUserOwnedData(TEST_USER_ID);
        }
    }

    @Test
    @DisplayName("库中哈希仍为校验时读到的值时，替换为新哈希并清空盐值")
    void upgradePasswordHash_hashUnchanged_shouldReplaceHashAndClearSalt() {
        userCommandService.upgradePasswordHash(TEST_USER_ID, LEGACY_HASH, "upgraded-hash");

        User user = userMapper.selectById(TEST_USER_ID);
        assertEquals("upgraded-hash", user.getPassword());
        assertEquals(PasswordVerifyUtils.NO_SALT, user.getSalt());
    }

    @Test
    @DisplayName("库中哈希已被修改时，保留当前密码不覆盖")
    void upgradePasswordHash_hashChanged_shouldKeepCurrentPassword() {
        userCommandService.upgradePasswordHash(TEST_USER_ID, "hash-read-before-change", "upgraded-hash");

        User user = userMapper.selectById(TEST_USER_ID);
        assertEquals(LEGACY_HASH, user.getPassword());
        assertEquals(LEGACY_SALT, user.getSalt());
    }

    @ParameterizedTest(name = "oldPassword={0}")
    @NullSource
    @ValueSource(strings = "old-password")
    @DisplayName("修改密码时库中密码仍为校验时读到的值，写入准备好的新密码")
    void updatePasswordById_passwordUnchanged_shouldWritePreparedPassword(String oldPassword) {
        setPassword(oldPassword == null ? null : PasswordVerifyUtils.hash(oldPassword));
        stubPrepare(null);

        userCommandService.updatePasswordById(TEST_USER_ID, passwordRequest(oldPassword));

        User user = userMapper.selectById(TEST_USER_ID);
        assertEquals("prepared-hash", user.getPassword());
        assertEquals(PasswordVerifyUtils.NO_SALT, user.getSalt());
        assertEquals("[]", user.getPasswordHistory());
        assertNotNull(user.getPasswordUpdateTime());
    }

    @ParameterizedTest(name = "oldPassword={0}")
    @NullSource
    @ValueSource(strings = "old-password")
    @DisplayName("修改密码时准备新密码后密码已被修改，不写入并报告并发修改")
    void updatePasswordById_passwordChangedAfterPrepare_shouldKeepCurrentPassword(String oldPassword) {
        setPassword(oldPassword == null ? null : PasswordVerifyUtils.hash(oldPassword));
        stubPrepare("changed-elsewhere");

        BizException exception = assertThrows(BizException.class,
                () -> userCommandService.updatePasswordById(TEST_USER_ID, passwordRequest(oldPassword)));

        assertEquals(ErrorCode.BIZ_PASSWORD_CHANGED_CONCURRENTLY.getCode(), exception.getCode());
        assertEquals("changed-elsewhere", userMapper.selectById(TEST_USER_ID).getPassword());
        verify(auditLogService, never()).success(any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("免费版达到或超过 5 个业务用户后阻止新增和复制，但不影响编辑已有用户")
    void userLimit_blocksCreateAndCopy_butAllowsEditExisting() {
        List<Integer> legacyUserIds = List.of(1001, 1002, 1003, 1004, 1005);
        try {
            for (Integer id : legacyUserIds) {
                insertUser(id, "legacy-user-" + id);
            }

            SaveUserRequest editRequest = new SaveUserRequest();
            editRequest.setId(TEST_USER_ID);
            editRequest.setUsername("transaction-user");
            editRequest.setNickname("已更新昵称");
            editRequest.setEnable(true);
            User updated = userCommandService.saveOrUpdate(editRequest, null);
            assertEquals("已更新昵称", updated.getNickname());

            SaveUserRequest createRequest = new SaveUserRequest();
            createRequest.setUsername("over-limit-user");
            createRequest.setNickname("超限用户");
            createRequest.setEnable(true);
            BizException createError = assertThrows(BizException.class,
                    () -> userCommandService.saveOrUpdate(createRequest, null));
            assertEquals(ErrorCode.BIZ_LICENSE_USER_LIMIT_EXCEEDED.getCode(), createError.getCode());

            User source = userMapper.selectById(TEST_USER_ID);
            when(userQueryService.getById(TEST_USER_ID)).thenReturn(source);
            CopyUserRequest copyRequest = new CopyUserRequest();
            copyRequest.setFromId(TEST_USER_ID);
            copyRequest.setToUsername("copied-over-limit-user");
            copyRequest.setToNickname("复制超限用户");
            BizException copyError = assertThrows(BizException.class,
                    () -> userCommandService.copy(copyRequest, null));
            assertEquals(ErrorCode.BIZ_LICENSE_USER_LIMIT_EXCEEDED.getCode(), copyError.getCode());
        } finally {
            for (Integer id : legacyUserIds) {
                userMapper.deleteById(id);
            }
        }
    }

    private void insertUser(Integer id, String username) {
        User user = new User();
        user.setId(id);
        user.setUsername(username);
        user.setEnable(true);
        userMapper.insert(user);
    }

    private void insertUserOwnedData(Integer userId) {
        Date now = new Date();
        User2FA twoFactor = new User2FA();
        twoFactor.setUserId(userId);
        twoFactor.setSecret("secret-" + userId);
        twoFactor.setEnabled(true);
        twoFactor.setCreatedAt(now);
        user2FAMapper.insert(twoFactor);

        UserPasskey passkey = new UserPasskey();
        passkey.setUserId(userId);
        passkey.setCredentialId("credential-" + userId);
        passkey.setPublicKeyCose(new byte[]{1});
        passkey.setSignCount(0L);
        passkey.setCreatedAt(now);
        userPasskeyMapper.insert(passkey);

        UserPreference preference = new UserPreference();
        preference.setUserId(userId);
        preference.setPreferenceKey("theme");
        preference.setPreferenceValue("\"dark\"");
        preference.setCreateTime(now);
        preference.setUpdateTime(now);
        userPreferenceMapper.insert(preference);

        AccountEmailCode emailCode = new AccountEmailCode();
        emailCode.setPurpose(AccountEmailCodePurpose.RESET_PASSWORD);
        emailCode.setUserId(userId);
        emailCode.setEmail(userId + "@example.com");
        emailCode.setRequestToken("token-" + userId);
        emailCode.setCodeHash("hash");
        emailCode.setCodeSalt("salt");
        emailCode.setStatus("ACTIVE");
        emailCode.setExpiresAt(now);
        emailCode.setAttemptCount(0);
        emailCode.setLastSendAt(now);
        accountEmailCodeMapper.insert(emailCode);

        FileFavorite favorite = new FileFavorite();
        favorite.setUserId(userId);
        favorite.setStorageId(1);
        favorite.setFilePath("/docs/a.txt");
        favorite.setPathHash("hash-" + userId);
        favorite.setFileName("a.txt");
        favorite.setFileType(FileTypeEnum.FILE);
        favorite.setCreateTime(now);
        fileFavoriteMapper.insert(favorite);
    }

    private List<Long> countUserOwnedData(Integer userId) {
        return List.of(
                user2FAMapper.selectCount(Wrappers.<User2FA>lambdaQuery().eq(User2FA::getUserId, userId)),
                userPasskeyMapper.selectCount(Wrappers.<UserPasskey>lambdaQuery().eq(UserPasskey::getUserId, userId)),
                userPreferenceMapper.selectCount(
                        Wrappers.<UserPreference>lambdaQuery().eq(UserPreference::getUserId, userId)),
                accountEmailCodeMapper.selectCount(
                        Wrappers.<AccountEmailCode>lambdaQuery().eq(AccountEmailCode::getUserId, userId)),
                fileFavoriteMapper.selectCount(Wrappers.<FileFavorite>lambdaQuery().eq(FileFavorite::getUserId, userId)));
    }

    private void deleteUserOwnedData(Integer userId) {
        user2FAMapper.delete(Wrappers.<User2FA>lambdaQuery().eq(User2FA::getUserId, userId));
        userPasskeyMapper.delete(Wrappers.<UserPasskey>lambdaQuery().eq(UserPasskey::getUserId, userId));
        userPreferenceMapper.delete(Wrappers.<UserPreference>lambdaQuery().eq(UserPreference::getUserId, userId));
        accountEmailCodeMapper.delete(Wrappers.<AccountEmailCode>lambdaQuery().eq(AccountEmailCode::getUserId, userId));
        fileFavoriteMapper.delete(Wrappers.<FileFavorite>lambdaQuery().eq(FileFavorite::getUserId, userId));
    }

    private void setPassword(String passwordHash) {
        userMapper.update(null, Wrappers.<User>lambdaUpdate()
                .set(User::getPassword, passwordHash)
                .set(User::getSalt, PasswordVerifyUtils.NO_SALT)
                .eq(User::getId, TEST_USER_ID));
    }

    /**
     * 按传入用户的当前密码准备新密码；concurrentPassword 不为 null 时在准备期间由其他请求改为该密码。
     */
    private void stubPrepare(String concurrentPassword) {
        when(passwordPolicyService.prepare(any(User.class), eq("new-password"))).thenAnswer(invocation -> {
            User current = invocation.getArgument(0);
            if (concurrentPassword != null) {
                setPassword(concurrentPassword);
            }
            return new PasswordPolicyService.PreparedPassword(current.getPassword(), "prepared-hash", new Date(), "[]");
        });
    }

    private UpdateUserPwdRequest passwordRequest(String oldPassword) {
        UpdateUserPwdRequest request = new UpdateUserPwdRequest();
        request.setOldPassword(oldPassword);
        request.setNewPassword("new-password");
        request.setConfirmPassword("new-password");
        return request;
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan({"im.zhaojun.zfile.module.user.mapper", "im.zhaojun.zfile.module.favorite.mapper"})
    @Import({DataSourceBeanPostProcessor.class, UserCommandService.class, UserLicensePolicy.Default.class})
    static class TestApplication {

        @Bean
        FailingUserDeleteListener failingUserDeleteListener() {
            return new FailingUserDeleteListener();
        }

    }

    static class FailingUserDeleteListener {

        private boolean transactionActive;

        @EventListener
        void handleUserDelete(UserDeleteEvent event) {
            if (!TEST_USER_ID.equals(event.getId())) {
                return;
            }
            transactionActive = TransactionSynchronizationManager.isActualTransactionActive();
            throw new IllegalStateException("测试删除事件回滚");
        }

        boolean isTransactionActive() {
            return transactionActive;
        }

        void reset() {
            transactionActive = false;
        }

    }

}