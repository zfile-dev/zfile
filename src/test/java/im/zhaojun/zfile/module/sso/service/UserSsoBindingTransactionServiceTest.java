package im.zhaojun.zfile.module.sso.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import cn.hutool.crypto.SecureUtil;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.UncategorizedSQLException;
import java.sql.SQLException;
import java.util.Date;
import java.util.Map;
import java.util.stream.Stream;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.sso.mapper.UserSsoBindingMapper;
import im.zhaojun.zfile.module.sso.model.entity.UserSsoBinding;
import im.zhaojun.zfile.module.sso.model.enums.SsoProtocolType;
import im.zhaojun.zfile.module.sso.model.identity.ExternalIdentity;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.service.UserQueryService;
import im.zhaojun.zfile.module.user.service.UserCommandService;
import im.zhaojun.zfile.module.user.service.UserCommandService;
import im.zhaojun.zfile.module.user.service.UserQueryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("用户 SSO 绑定事务服务测试")
class UserSsoBindingTransactionServiceTest {

    @Mock private UserSsoBindingMapper userSsoBindingMapper;

    @Mock private UserQueryService userQueryService;

    @Mock private UserCommandService userCommandService;

    @Mock private AuditLogService auditLogService;

    private UserSsoBindingTransactionService service;

    @BeforeEach
    void setUp() {
        service = new UserSsoBindingTransactionService(userSsoBindingMapper, userQueryService, userCommandService,
                auditLogService);
    }

    @Nested
    @DisplayName("绑定约束")
    class BindTest {

        @Test
        @DisplayName("同一外部身份不能绑定其他用户")
        void bind_externalIdentityOwnedByOtherUser_shouldReject() {
            when(userQueryService.getById(10)).thenReturn(enabledUser(10));
            UserSsoBinding existing = new UserSsoBinding();
            existing.setUserId(11);
            when(userSsoBindingMapper.findByConfigIdAndSubject(1, "subject-1")).thenReturn(existing);

            BizException exception = assertThrows(BizException.class,
                    () -> service.bind(10, oauthIdentity(), "FIRST_LOGIN"));

            assertEquals(ErrorCode.BIZ_SSO_BINDING_CONFLICT.getCode(), exception.getCode());
            verify(userSsoBindingMapper, never()).insert(any(UserSsoBinding.class));
        }

        @Test
        @DisplayName("OIDC 同用户同 subject 但 issuer 不一致仍拒绝")
        void bind_oidcIssuerMismatch_shouldReject() {
            when(userQueryService.getById(10)).thenReturn(enabledUser(10));
            UserSsoBinding existing = new UserSsoBinding();
            existing.setUserId(10);
            existing.setIssuer("https://old-issuer.example.com");
            when(userSsoBindingMapper.findByConfigIdAndSubject(1, "subject-1")).thenReturn(existing);
            ExternalIdentity identity = new ExternalIdentity(1, "oidc", SsoProtocolType.OIDC,
                    "https://new-issuer.example.com", "subject-1", null, null, null, null);

            assertThrows(BizException.class, () -> service.bind(10, identity, "FIRST_LOGIN"));
        }

        @Test
        @DisplayName("重复绑定当前用户按幂等成功")
        void bind_sameUserSameIdentity_shouldReturnExisting() {
            when(userQueryService.getById(10)).thenReturn(enabledUser(10));
            UserSsoBinding existing = new UserSsoBinding();
            existing.setId(5);
            existing.setUserId(10);
            when(userSsoBindingMapper.findByConfigIdAndSubject(1, "subject-1")).thenReturn(existing);

            UserSsoBinding result = service.bind(10, oauthIdentity(), "FIRST_LOGIN");

            assertSame(existing, result);
            verify(userSsoBindingMapper, never()).insert(any(UserSsoBinding.class));
        }

    }

    @Nested
    @DisplayName("绑定写入")
    class BindWriteTest {

        @Test
        @DisplayName("新外部身份写入绑定并审计来源和 subject 摘要，审计不含明文 subject")
        void bind_newIdentity_insertsBindingAndAudits() {
            when(userQueryService.getById(10)).thenReturn(enabledUser(10));
            ExternalIdentity identity = new ExternalIdentity(1, "github", SsoProtocolType.OAUTH2, null,
                    "subject-1", "demo", "demo@example.com", "Demo", "https://avatar.example.com/a.png");

            UserSsoBinding result = service.bind(10, identity, "USER_ACTIVE");

            ArgumentCaptor<UserSsoBinding> captor = ArgumentCaptor.forClass(UserSsoBinding.class);
            verify(userSsoBindingMapper).insert(captor.capture());
            UserSsoBinding saved = captor.getValue();
            assertSame(saved, result);
            assertEquals(10, saved.getUserId());
            assertEquals(1, saved.getSsoConfigId());
            assertEquals("subject-1", saved.getSubject());
            assertEquals("demo", saved.getExternalUsername());
            assertEquals("demo@example.com", saved.getExternalEmail());
            assertEquals("Demo", saved.getDisplayName());
            assertEquals("https://avatar.example.com/a.png", saved.getAvatar());
            assertNotNull(saved.getCreatedAt());
            assertEquals(saved.getCreatedAt(), saved.getUpdatedAt());
            ArgumentCaptor<Object> detail = ArgumentCaptor.forClass(Object.class);
            verify(auditLogService).success(eq(AuditLogActionEnum.SSO_BIND), eq("SSO_BINDING"), any(), eq("github"),
                    eq("绑定 SSO 外部账号"), detail.capture());
            assertEquals(Map.of("userId", 10, "provider", "github", "source", "USER_ACTIVE",
                    "subjectHash", SecureUtil.sha256("subject-1")), detail.getValue());
        }

        @ParameterizedTest(name = "[{index}] userId={0}")
        @MethodSource("im.zhaojun.zfile.module.sso.service.UserSsoBindingTransactionServiceTest#nonRealUserIds")
        @DisplayName("空用户 ID、新用户模板和匿名虚拟用户不能绑定")
        void bind_nonRealUser_rejectedWithoutLookup(Integer userId) {
            BizException exception = assertThrows(BizException.class,
                    () -> service.bind(userId, oauthIdentity(), "FIRST_LOGIN"));

            assertEquals(ErrorCode.BIZ_SSO_BINDING_CONFLICT.getCode(), exception.getCode());
            verifyNoInteractions(userQueryService, userSsoBindingMapper, auditLogService);
        }

        @ParameterizedTest(name = "[{index}] enable={0}")
        @CsvSource(value = {"false", "NIL"}, nullValues = "NIL")
        @DisplayName("用户被禁用或启用状态缺失时拒绝绑定")
        void bind_disabledUser_rejected(Boolean enable) {
            User user = enabledUser(10);
            user.setEnable(enable);
            when(userQueryService.getById(10)).thenReturn(user);

            BizException exception = assertThrows(BizException.class,
                    () -> service.bind(10, oauthIdentity(), "FIRST_LOGIN"));

            assertEquals(ErrorCode.BIZ_USER_DISABLED.getCode(), exception.getCode());
            verifyNoInteractions(userSsoBindingMapper);
        }

        @Test
        @DisplayName("用户不存在时拒绝绑定")
        void bind_missingUser_rejected() {
            when(userQueryService.getById(10)).thenReturn(null);

            BizException exception = assertThrows(BizException.class,
                    () -> service.bind(10, oauthIdentity(), "FIRST_LOGIN"));

            assertEquals(ErrorCode.BIZ_USER_DISABLED.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("用户在同一服务商下已有其他外部身份时拒绝")
        void bind_userAlreadyBoundToProvider_rejected() {
            when(userQueryService.getById(10)).thenReturn(enabledUser(10));
            when(userSsoBindingMapper.findByUserIdAndConfigId(10, 1)).thenReturn(new UserSsoBinding());

            BizException exception = assertThrows(BizException.class,
                    () -> service.bind(10, oauthIdentity(), "FIRST_LOGIN"));

            assertEquals(ErrorCode.BIZ_SSO_BINDING_CONFLICT.getCode(), exception.getCode());
            verify(userSsoBindingMapper, never()).insert(any(UserSsoBinding.class));
            verifyNoInteractions(auditLogService);
        }

        @Test
        @DisplayName("并发写入触发唯一约束时转换为绑定冲突并保留原因")
        void bind_duplicateKey_conflictWithCause() {
            when(userQueryService.getById(10)).thenReturn(enabledUser(10));
            DuplicateKeyException duplicate = new DuplicateKeyException("uk_sso_subject");
            when(userSsoBindingMapper.insert(any(UserSsoBinding.class))).thenThrow(duplicate);

            BizException exception = assertThrows(BizException.class,
                    () -> service.bind(10, oauthIdentity(), "FIRST_LOGIN"));

            assertEquals(ErrorCode.BIZ_SSO_BINDING_CONFLICT.getCode(), exception.getCode());
            assertSame(duplicate, exception.getCause());
            verifyNoInteractions(auditLogService);
        }

        @Test
        @DisplayName("SQLite 唯一约束冲突被翻译为未分类异常时同样转换为绑定冲突并保留原因")
        void bind_sqliteUnique_conflictWithCause() {
            when(userQueryService.getById(10)).thenReturn(enabledUser(10));
            UncategorizedSQLException sqliteUnique = new UncategorizedSQLException("insert", "sql",
                    new SQLException("[SQLITE_CONSTRAINT_UNIQUE] UNIQUE constraint failed: t.c", null, 2067));
            when(userSsoBindingMapper.insert(any(UserSsoBinding.class))).thenThrow(sqliteUnique);

            BizException exception = assertThrows(BizException.class,
                    () -> service.bind(10, oauthIdentity(), "FIRST_LOGIN"));

            assertEquals(ErrorCode.BIZ_SSO_BINDING_CONFLICT.getCode(), exception.getCode());
            assertSame(sqliteUnique, exception.getCause());
        }

        @Test
        @DisplayName("非唯一约束的写入失败原样抛出")
        void bind_notNullViolation_propagates() {
            when(userQueryService.getById(10)).thenReturn(enabledUser(10));
            UncategorizedSQLException notNull = new UncategorizedSQLException("insert", "sql",
                    new SQLException("[SQLITE_CONSTRAINT_NOTNULL] NOT NULL constraint failed: t.c", null, 1299));
            when(userSsoBindingMapper.insert(any(UserSsoBinding.class))).thenThrow(notNull);

            assertSame(notNull, assertThrows(UncategorizedSQLException.class,
                    () -> service.bind(10, oauthIdentity(), "FIRST_LOGIN")));
            verifyNoInteractions(auditLogService);
        }

        @Test
        @DisplayName("OIDC 同用户同 subject 且 issuer 一致时幂等命中")
        void bind_oidcSameIssuer_returnsExisting() {
            when(userQueryService.getById(10)).thenReturn(enabledUser(10));
            UserSsoBinding existing = new UserSsoBinding();
            existing.setUserId(10);
            existing.setIssuer("https://issuer.example.com");
            when(userSsoBindingMapper.findByConfigIdAndSubject(1, "subject-1")).thenReturn(existing);
            ExternalIdentity identity = new ExternalIdentity(1, "oidc", SsoProtocolType.OIDC,
                    "https://issuer.example.com", "subject-1", null, null, null, null);

            assertSame(existing, service.bind(10, identity, "FIRST_LOGIN"));
        }

        @Test
        @DisplayName("OAuth2 绑定不比较 issuer")
        void bind_oauth2IgnoresIssuer_returnsExisting() {
            when(userQueryService.getById(10)).thenReturn(enabledUser(10));
            UserSsoBinding existing = new UserSsoBinding();
            existing.setUserId(10);
            existing.setIssuer("legacy-issuer");
            when(userSsoBindingMapper.findByConfigIdAndSubject(1, "subject-1")).thenReturn(existing);

            assertSame(existing, service.bind(10, oauthIdentity(), "FIRST_LOGIN"));
        }

    }

    @Nested
    @DisplayName("JIT 建号")
    class JitCreateTest {

        @Test
        @DisplayName("外部用户名规范化后未占用时作为用户名，昵称取显示名，邮箱去空白后作为待验证邮箱")
        void jitCreate_preferredUsernameFree_usesNormalizedUsername() {
            ExternalIdentity identity = new ExternalIdentity(1, "github", SsoProtocolType.OAUTH2, null,
                    "subject-1", " Demo.User ", "  demo@example.com ", "Demo Name", null);
            when(userCommandService.checkDuplicateUsername(null, "demo_user")).thenReturn(false);
            when(userCommandService.checkDuplicateUsername(null, "demo@example.com")).thenReturn(false);
            when(userCommandService.createSsoJitUser("demo_user", "Demo Name", "demo@example.com")).thenReturn(20);

            UserSsoBindingTransactionService.JitCreateResult result = service.jitCreate(identity);

            assertEquals(20, result.userId());
            assertEquals(20, result.binding().getUserId());
            assertEquals("subject-1", result.binding().getSubject());
            verify(userSsoBindingMapper).insert(result.binding());
            verify(auditLogService).success(eq(AuditLogActionEnum.SSO_JIT_CREATE), eq("USER"), eq(20),
                    eq("demo_user"), any(), eq(Map.of("provider", "github",
                            "subjectHash", SecureUtil.sha256("subject-1"))));
        }

        @Test
        @DisplayName("邮箱为空时不检查重复且待验证邮箱为空，昵称回退到外部用户名")
        void jitCreate_blankEmail_nicknameFallsBackToExternalUsername() {
            ExternalIdentity identity = new ExternalIdentity(1, "github", SsoProtocolType.OAUTH2, null,
                    "subject-1", "demo", "  ", null, null);
            when(userCommandService.checkDuplicateUsername(null, "demo")).thenReturn(false);
            when(userCommandService.createSsoJitUser("demo", "demo", null)).thenReturn(20);

            assertEquals(20, service.jitCreate(identity).userId());
        }

        @Test
        @DisplayName("邮箱已属于其他账号时拒绝建号")
        void jitCreate_duplicateEmail_rejectedBeforeCreatingUser() {
            ExternalIdentity identity = new ExternalIdentity(1, "github", SsoProtocolType.OAUTH2, null,
                    "subject-1", "demo", "demo@example.com", null, null);
            when(userCommandService.checkDuplicateUsername(null, "demo")).thenReturn(false);
            when(userCommandService.checkDuplicateUsername(null, "demo@example.com")).thenReturn(true);

            assertThrows(BizException.class, () -> service.jitCreate(identity));

            verify(userCommandService, never()).createSsoJitUser(any(), any(), any());
            verifyNoInteractions(userSsoBindingMapper, auditLogService);
        }

        @Test
        @DisplayName("外部用户名被占用时使用服务商前缀加六位随机数字")
        void jitCreate_usernameTaken_usesProviderPrefixedRandomName() {
            ExternalIdentity identity = new ExternalIdentity(1, "Git Hub", SsoProtocolType.OAUTH2, null,
                    "subject-1", "taken", null, null, null);
            when(userCommandService.checkDuplicateUsername(null, "taken")).thenReturn(true);
            when(userCommandService.checkDuplicateUsername(eq(null), startsWithSsoPrefix("sso_git_hub_"))).thenReturn(false);
            when(userCommandService.createSsoJitUser(startsWithSsoPrefix("sso_git_hub_"), eq("taken"), isNull())).thenReturn(20);

            service.jitCreate(identity);

            ArgumentCaptor<String> username = ArgumentCaptor.forClass(String.class);
            verify(userCommandService).createSsoJitUser(username.capture(), eq("taken"), isNull());
            assertTrue(username.getValue().matches("sso_git_hub_\\d{6}"), username.getValue());
        }

        @Test
        @DisplayName("没有外部用户名和显示名时使用 user 前缀的用户名，昵称同为该用户名")
        void jitCreate_noUsernameNoProvider_usesDefaultPrefixAndNickname() {
            ExternalIdentity identity = new ExternalIdentity(1, " ", SsoProtocolType.OAUTH2, null,
                    "subject-1", null, null, null, null);
            when(userCommandService.checkDuplicateUsername(eq(null), startsWithSsoPrefix("sso_user_"))).thenReturn(false);
            when(userCommandService.createSsoJitUser(startsWithSsoPrefix("sso_user_"), startsWithSsoPrefix("sso_user_"), isNull()))
                    .thenReturn(20);

            service.jitCreate(identity);

            ArgumentCaptor<String> username = ArgumentCaptor.forClass(String.class);
            ArgumentCaptor<String> nickname = ArgumentCaptor.forClass(String.class);
            verify(userCommandService).createSsoJitUser(username.capture(), nickname.capture(), isNull());
            assertEquals(username.getValue(), nickname.getValue());
        }

        @Test
        @DisplayName("用户名只含非法字符时规范化为下划线")
        void jitCreate_illegalCharacters_replacedWithUnderscore() {
            ExternalIdentity identity = new ExternalIdentity(1, "github", SsoProtocolType.OAUTH2, null,
                    "subject-1", "张三@公司", null, null, null);
            when(userCommandService.checkDuplicateUsername(null, "_____")).thenReturn(false);
            when(userCommandService.createSsoJitUser("_____", "张三@公司", null)).thenReturn(20);

            service.jitCreate(identity);

            verify(userCommandService).createSsoJitUser("_____", "张三@公司", null);
        }

        @Test
        @DisplayName("外部用户名超过 48 字符时截断")
        void jitCreate_longUsername_truncatedToFortyEight() {
            String longName = "a".repeat(60);
            ExternalIdentity identity = new ExternalIdentity(1, "github", SsoProtocolType.OAUTH2, null,
                    "subject-1", longName, null, null, null);
            when(userCommandService.checkDuplicateUsername(null, "a".repeat(48))).thenReturn(false);
            when(userCommandService.createSsoJitUser("a".repeat(48), longName, null)).thenReturn(20);

            service.jitCreate(identity);

            verify(userCommandService).createSsoJitUser("a".repeat(48), longName, null);
        }

        @Test
        @DisplayName("随机用户名连续三次冲突时放弃建号")
        void jitCreate_randomNamesAlwaysTaken_givesUp() {
            ExternalIdentity identity = new ExternalIdentity(1, "github", SsoProtocolType.OAUTH2, null,
                    "subject-1", null, null, null, null);
            when(userCommandService.checkDuplicateUsername(eq(null), anyString())).thenReturn(true);

            assertThrows(BizException.class, () -> service.jitCreate(identity));

            verify(userCommandService, org.mockito.Mockito.times(3)).checkDuplicateUsername(eq(null), anyString());
            verify(userCommandService, never()).createSsoJitUser(any(), any(), any());
        }

        @Test
        @DisplayName("服务商标识过长时前缀截断到 32 字符")
        void jitCreate_longProvider_prefixTruncated() {
            ExternalIdentity identity = new ExternalIdentity(1, "p".repeat(60), SsoProtocolType.OAUTH2, null,
                    "subject-1", null, null, null, null);
            when(userCommandService.checkDuplicateUsername(eq(null), anyString())).thenReturn(false);
            when(userCommandService.createSsoJitUser(anyString(), anyString(), isNull())).thenReturn(20);

            service.jitCreate(identity);

            ArgumentCaptor<String> username = ArgumentCaptor.forClass(String.class);
            verify(userCommandService).createSsoJitUser(username.capture(), anyString(), isNull());
            assertEquals(("sso_" + "p".repeat(28)), username.getValue().substring(0, 32));
            assertEquals(38, username.getValue().length());
        }

        private String startsWithSsoPrefix(String prefix) {
            return org.mockito.ArgumentMatchers.startsWith(prefix);
        }

    }

    @Nested
    @DisplayName("解绑")
    class DeleteTest {

        @Test
        @DisplayName("用户自助解绑删除绑定并写入用户解绑审计")
        void delete_ownBinding_deletesAndAudits() {
            UserSsoBinding binding = binding(5, 10);
            when(userSsoBindingMapper.selectById(5)).thenReturn(binding);
            when(userSsoBindingMapper.deleteByIdAndUserId(5, 10)).thenReturn(1);

            assertSame(binding, service.delete(5, 10, false));

            verify(auditLogService).success(eq(AuditLogActionEnum.SSO_UNBIND), eq("SSO_BINDING"), eq(5), isNull(),
                    eq("解绑 SSO 外部账号"), eq(Map.of("userId", 10, "ssoConfigId", 1,
                            "subjectHash", SecureUtil.sha256("subject-1"))));
        }

        @Test
        @DisplayName("管理员强制解绑写入管理员解绑审计")
        void delete_adminOperation_auditsAdminUnbind() {
            when(userSsoBindingMapper.selectById(5)).thenReturn(binding(5, 10));
            when(userSsoBindingMapper.deleteByIdAndUserId(5, 10)).thenReturn(1);

            service.delete(5, 10, true);

            verify(auditLogService).success(eq(AuditLogActionEnum.SSO_ADMIN_UNBIND), eq("SSO_BINDING"), eq(5),
                    isNull(), eq("管理员强制解绑 SSO 外部账号"), any());
        }

        @Test
        @DisplayName("绑定不存在或属于其他用户时不删除")
        void delete_missingOrForeignBinding_notFound() {
            when(userSsoBindingMapper.selectById(5)).thenReturn(binding(5, 11));
            when(userSsoBindingMapper.selectById(6)).thenReturn(null);

            BizException foreign = assertThrows(BizException.class, () -> service.delete(5, 10, false));
            BizException missing = assertThrows(BizException.class, () -> service.delete(6, 10, false));

            assertEquals(ErrorCode.BIZ_SSO_BINDING_NOT_FOUND.getCode(), foreign.getCode());
            assertEquals(ErrorCode.BIZ_SSO_BINDING_NOT_FOUND.getCode(), missing.getCode());
            verify(userSsoBindingMapper, never()).deleteByIdAndUserId(any(), any());
            verifyNoInteractions(auditLogService);
        }

        @Test
        @DisplayName("删除影响行数不为 1 时视为不存在且不写审计")
        void delete_concurrentlyRemoved_notFoundWithoutAudit() {
            when(userSsoBindingMapper.selectById(5)).thenReturn(binding(5, 10));
            when(userSsoBindingMapper.deleteByIdAndUserId(5, 10)).thenReturn(0);

            BizException exception = assertThrows(BizException.class, () -> service.delete(5, 10, false));

            assertEquals(ErrorCode.BIZ_SSO_BINDING_NOT_FOUND.getCode(), exception.getCode());
            verifyNoInteractions(auditLogService);
        }

        private UserSsoBinding binding(Integer id, Integer userId) {
            UserSsoBinding binding = new UserSsoBinding();
            binding.setId(id);
            binding.setUserId(userId);
            binding.setSsoConfigId(1);
            binding.setSubject("subject-1");
            return binding;
        }

    }

    private ExternalIdentity oauthIdentity() {
        return new ExternalIdentity(1, "github", SsoProtocolType.OAUTH2,
                null, "subject-1", "demo", null, null, null);
    }

    private User enabledUser(Integer id) {
        User user = new User();
        user.setId(id);
        user.setEnable(true);
        return user;
    }


    static Stream<Integer> nonRealUserIds() {
        return Stream.of(null, UserConstant.NEW_USER_TEMPLATE_ID, UserConstant.ANONYMOUS_ID);
    }

}