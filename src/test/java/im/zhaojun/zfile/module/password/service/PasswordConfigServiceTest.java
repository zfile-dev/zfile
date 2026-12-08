package im.zhaojun.zfile.module.password.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.password.model.dto.VerifyResultDTO;
import im.zhaojun.zfile.module.password.model.entity.PasswordConfig;
import im.zhaojun.zfile.module.password.model.enums.PasswordMatchModeEnum;
import im.zhaojun.zfile.module.share.context.ShareAccessContext;
import im.zhaojun.zfile.module.storage.event.StorageSourceCopyEvent;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link PasswordConfigService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PasswordConfigService 单元测试")
class PasswordConfigServiceTest {

    @Mock
    private PasswordConfigQueryService passwordConfigQueryService;

    @Mock
    private PasswordConfigCommandService passwordConfigCommandService;

    @Mock
    private UserStorageSourceService userStorageSourceService;

    @Mock
    private AuditLogService auditLogService;

    @InjectMocks
    private PasswordConfigService passwordConfigService;

    @AfterEach
    void tearDown() {
        ShareAccessContext.clear();
    }

    @Nested
    @DisplayName("verifyPassword")
    class VerifyPasswordTest {

        @ParameterizedTest
        @CsvSource({
                "FOLDER_NAME_CONTAINS, secret, /secret",
                "FOLDER_NAME_CONTAINS, secret, /secret/sub",
                "FOLDER_AND_CHILDREN, /docs, /docs/sub",
                "FOLDER_AND_CHILDREN, /, /docs"
        })
        @DisplayName("自动规则命中顶层目录和直接子级时必须校验密码")
        void verifyPassword_generatedRule_shouldRequirePassword(PasswordMatchModeEnum mode, String target, String path) {
            PasswordConfig config = createPasswordConfig(null, "123456");
            config.setMatchMode(mode);
            config.setMatchTarget(target);
            new PasswordRuleAssembler().fillForPersist(config);
            when(passwordConfigQueryService.findByStorageId(1)).thenReturn(List.of(config));

            VerifyResultDTO result = passwordConfigService.verifyPassword(1, path, null);

            assertEquals(ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_REQUIRED, result.getErrorCode());
        }

        @Test
        @DisplayName("没有规则时应校验通过")
        void verifyPassword_noRules_shouldSuccess() {
            when(passwordConfigQueryService.findByStorageId(1)).thenReturn(Collections.emptyList());

            VerifyResultDTO result = passwordConfigService.verifyPassword(1, "/docs/file.txt", null);

            assertTrue(result.isPassed());
            assertNull(result.getErrorCode());
        }

        @Test
        @DisplayName("命中规则但未输入密码时应返回必填错误")
        void verifyPassword_matchedRuleWithoutInput_shouldReturnRequiredError() {
            String expression = "/docs/**";
            when(passwordConfigQueryService.findByStorageId(1))
                    .thenReturn(List.of(createPasswordConfig(expression, "123456")));

            VerifyResultDTO result = passwordConfigService.verifyPassword(1, "/docs/file.txt", null);

            assertEquals(ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_REQUIRED, result.getErrorCode());
        }

        @Test
        @DisplayName("密码错误时应返回密码错误")
        void verifyPassword_wrongPassword_shouldReturnPasswordError() {
            String expression = "/docs/**";
            when(passwordConfigQueryService.findByStorageId(1))
                    .thenReturn(List.of(createPasswordConfig(expression, "123456")));

            VerifyResultDTO result = passwordConfigService.verifyPassword(1, "/docs/file.txt", "bad-password");

            assertEquals(ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_ERROR, result.getErrorCode());
        }

        @Test
        @DisplayName("已入库的规则表达式不合法时应抛出异常而不是放行")
        void verifyPassword_invalidStoredExpression_shouldThrow() {
            when(passwordConfigQueryService.findByStorageId(7))
                    .thenReturn(List.of(createPasswordConfig("/docs/{", "123456")));

            BizException exception = assertThrows(BizException.class,
                    () -> passwordConfigService.verifyPassword(7, "/docs/file.txt", null));

            assertEquals(ErrorCode.SYSTEM_ERROR.getCode(), exception.getCode());
            assertTrue(exception.getMessage().contains("/docs/{"), exception.getMessage());
            assertTrue(exception.getMessage().contains("7"), exception.getMessage());
            assertNotNull(exception.getCause());
        }

        @Test
        @DisplayName("去除空白字符后相同的密码应校验通过")
        void verifyPassword_trimmedPassword_shouldSuccess() {
            String expression = "/docs/**";
            when(passwordConfigQueryService.findByStorageId(1))
                    .thenReturn(List.of(createPasswordConfig(expression, " 123456 \n")));

            VerifyResultDTO result = passwordConfigService.verifyPassword(1, "/docs/file.txt", "123456");

            assertTrue(result.isPassed());
            assertEquals(expression, result.getPattern());
        }

        @Test
        @DisplayName("命中新模式规则时返回 expression 而不是 matchTarget 作为 passwordPattern")
        void verifyPassword_newModeRule_shouldReturnExpressionAsPattern() {
            String expression = "/docs/**";
            PasswordConfig passwordConfig = createPasswordConfig(expression, "123456");
            passwordConfig.setMatchMode(PasswordMatchModeEnum.FOLDER_AND_DESCENDANTS);
            passwordConfig.setMatchTarget("/docs");
            when(passwordConfigQueryService.findByStorageId(1)).thenReturn(List.of(passwordConfig));

            VerifyResultDTO result = passwordConfigService.verifyPassword(1, "/docs/file.txt", "123456");

            assertTrue(result.isPassed());
            assertEquals(expression, result.getPattern());
        }

    }

    @Nested
    @DisplayName("分享场景跳过文件夹密码")
    class ShareScopeSkipTest {

        private static final Integer STORAGE_ID = 1;

        private static final String FULL_PATH = "/docs/secret.txt";

        private static final Integer SHARE_USER_ID = 99;

        @Test
        @DisplayName("分享场景但分享自身未配置忽略时不绕过")
        void verifyPassword_shareScope_flagFalse_doesNotSkip() {
            ShareAccessContext.setShareAccess("shareKey", "/docs", SHARE_USER_ID, false);
            when(passwordConfigQueryService.findByStorageId(STORAGE_ID))
                    .thenReturn(List.of(createPasswordConfig("/docs/**", "123456")));

            VerifyResultDTO result = passwordConfigService.verifyPassword(STORAGE_ID, FULL_PATH, null);

            assertEquals(ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_REQUIRED, result.getErrorCode());
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = "wrong-password")
        @DisplayName("分享自身配置忽略时未输入或输入错误密码都校验通过")
        void verifyPassword_shareScope_flagTrue_passes(String password) {
            ShareAccessContext.setShareAccess("shareKey", "/docs", SHARE_USER_ID, true);

            VerifyResultDTO result = passwordConfigService.verifyPassword(STORAGE_ID, FULL_PATH, password);

            assertTrue(result.isPassed());
            assertNull(result.getErrorCode());
            verifyNoInteractions(passwordConfigQueryService);
        }

    }

    @Nested
    @DisplayName("resolveProtectedFolderPaths")
    class ResolveProtectedFolderPathsTest {

        private static final Integer STORAGE_ID = 1;

        @Test
        @DisplayName("入参为空时返回空集且不查询任何依赖")
        void resolveProtectedFolderPaths_emptyInput_returnsEmpty() {
            Set<String> result = passwordConfigService.resolveProtectedFolderPaths(
                    STORAGE_ID, null, Collections.emptyList());

            assertTrue(result.isEmpty());
            verifyNoInteractions(passwordConfigQueryService, userStorageSourceService);
        }

        @Test
        @DisplayName("存储源无密码规则时返回空集")
        void resolveProtectedFolderPaths_noRules_returnsEmpty() {
            when(passwordConfigQueryService.findByStorageId(STORAGE_ID)).thenReturn(Collections.emptyList());

            Set<String> result = passwordConfigService.resolveProtectedFolderPaths(
                    STORAGE_ID, null, List.of("/docs", "/photos"));

            assertTrue(result.isEmpty());
        }

        @Test
        @DisplayName("命中规则的文件夹被标记，未命中的不标记")
        void resolveProtectedFolderPaths_partialMatch_marksOnlyMatched() {
            when(passwordConfigQueryService.findByStorageId(STORAGE_ID))
                    .thenReturn(List.of(createPasswordConfig("/docs/**", "123456")));

            Set<String> result = passwordConfigService.resolveProtectedFolderPaths(
                    STORAGE_ID, null, List.of("/docs", "/photos"));

            assertEquals(Set.of("/docs"), result);
        }

        @Test
        @DisplayName("受保护目录下的所有子文件夹都被标记（嵌套全标记）")
        void resolveProtectedFolderPaths_nestedFolders_allMarked() {
            when(passwordConfigQueryService.findByStorageId(STORAGE_ID))
                    .thenReturn(List.of(createPasswordConfig("/docs/**", "123456")));

            Set<String> result = passwordConfigService.resolveProtectedFolderPaths(
                    STORAGE_ID, null, List.of("/docs/a", "/docs/b"));

            assertEquals(Set.of("/docs/a", "/docs/b"), result);
        }

        @Test
        @DisplayName("已入库的规则表达式不合法时应抛出异常而不是视为未受保护")
        void resolveProtectedFolderPaths_invalidStoredExpression_shouldThrow() {
            when(passwordConfigQueryService.findByStorageId(STORAGE_ID))
                    .thenReturn(List.of(createPasswordConfig("/docs/{", "123456")));

            BizException exception = assertThrows(BizException.class,
                    () -> passwordConfigService.resolveProtectedFolderPaths(STORAGE_ID, null, List.of("/docs")));

            assertEquals(ErrorCode.SYSTEM_ERROR.getCode(), exception.getCode());
            assertTrue(exception.getMessage().contains("/docs/{"), exception.getMessage());
        }

        @Test
        @DisplayName("命中非首条规则的文件夹也被标记（与规则顺序无关）")
        void resolveProtectedFolderPaths_matchNonFirstRule_marked() {
            when(passwordConfigQueryService.findByStorageId(STORAGE_ID))
                    .thenReturn(List.of(
                            createPasswordConfig("/photos/**", "111111"),
                            createPasswordConfig("/docs/**", "123456")));

            Set<String> result = passwordConfigService.resolveProtectedFolderPaths(
                    STORAGE_ID, null, List.of("/docs/secret"));

            assertEquals(Set.of("/docs/secret"), result);
        }

        @Test
        @DisplayName("当前用户拥有忽略密码权限时返回空集且不查询规则")
        void resolveProtectedFolderPaths_ignorePasswordPermission_returnsEmpty() {
            when(userStorageSourceService.hasCurrentUserStorageOperatorPermission(
                    STORAGE_ID, FileOperatorTypeEnum.IGNORE_PASSWORD)).thenReturn(true);

            Set<String> result = passwordConfigService.resolveProtectedFolderPaths(
                    STORAGE_ID, null, List.of("/docs"));

            assertTrue(result.isEmpty());
            verifyNoInteractions(passwordConfigQueryService);
        }

        @Test
        @DisplayName("分享自身配置忽略文件夹密码时返回空集且不查询规则")
        void resolveProtectedFolderPaths_shareIgnoreFolderPassword_returnsEmpty() {
            ShareAccessContext.setShareAccess("shareKey", "/docs", 99, true);

            Set<String> result = passwordConfigService.resolveProtectedFolderPaths(
                    STORAGE_ID, null, List.of("/docs"));

            assertTrue(result.isEmpty());
            verifyNoInteractions(passwordConfigQueryService);
        }

    }

    @Nested
    @DisplayName("生效时间区间")
    class EffectiveTimeTest {

        @Test
        @DisplayName("规则已过期时校验通过(视为无密码规则)")
        void verifyPassword_expiredRule_shouldSuccess() {
            PasswordConfig config = createPasswordConfig("/docs/**", "123456");
            config.setEffectiveEndTime(new Date(System.currentTimeMillis() - 86_400_000L));
            when(passwordConfigQueryService.findByStorageId(1)).thenReturn(List.of(config));

            VerifyResultDTO result = passwordConfigService.verifyPassword(1, "/docs/file.txt", null);

            assertTrue(result.isPassed());
            assertNull(result.getErrorCode());
        }

        @Test
        @DisplayName("规则未到生效时间时校验通过(视为无密码规则)")
        void verifyPassword_notYetEffective_shouldSuccess() {
            PasswordConfig config = createPasswordConfig("/docs/**", "123456");
            config.setEffectiveStartTime(new Date(System.currentTimeMillis() + 86_400_000L));
            when(passwordConfigQueryService.findByStorageId(1)).thenReturn(List.of(config));

            VerifyResultDTO result = passwordConfigService.verifyPassword(1, "/docs/file.txt", null);

            assertTrue(result.isPassed());
            assertNull(result.getErrorCode());
        }

        @Test
        @DisplayName("规则在生效区间内时正常要求密码")
        void verifyPassword_withinRange_shouldRequirePassword() {
            PasswordConfig config = createPasswordConfig("/docs/**", "123456");
            config.setEffectiveStartTime(new Date(System.currentTimeMillis() - 86_400_000L));
            config.setEffectiveEndTime(new Date(System.currentTimeMillis() + 86_400_000L));
            when(passwordConfigQueryService.findByStorageId(1)).thenReturn(List.of(config));

            VerifyResultDTO result = passwordConfigService.verifyPassword(1, "/docs/file.txt", null);

            assertEquals(ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_REQUIRED, result.getErrorCode());
        }

        @Test
        @DisplayName("规则已过期时不标记受保护文件夹")
        void resolveProtectedFolderPaths_expiredRule_notMarked() {
            PasswordConfig config = createPasswordConfig("/docs/**", "123456");
            config.setEffectiveEndTime(new Date(System.currentTimeMillis() - 86_400_000L));
            when(passwordConfigQueryService.findByStorageId(1)).thenReturn(List.of(config));

            Set<String> result = passwordConfigService.resolveProtectedFolderPaths(1, null, List.of("/docs"));

            assertTrue(result.isEmpty());
        }

    }

    @Nested
    @DisplayName("recordVerifyFail")
    class RecordVerifyFailTest {

        @ParameterizedTest
        @CsvSource(value = {"a.txt", "NULL"}, nullValues = "NULL")
        @DisplayName("记录文件夹密码校验失败审计，给出文件或文件夹名称时明细才包含该项")
        void recordVerifyFail_shouldRecordReasonAndGivenName(String fileOrFolderName) {
            passwordConfigService.recordVerifyFail("local", "/docs", fileOrFolderName, "fileList", "docs",
                    VerifyResultDTO.fail(ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_ERROR));

            ArgumentCaptor<Object> detailCaptor = ArgumentCaptor.forClass(Object.class);
            verify(auditLogService).fail(eq(AuditLogActionEnum.FILE_PASSWORD_VERIFY_FAIL), eq("FILE"), isNull(),
                    eq("docs"), eq("文件夹密码校验失败"), detailCaptor.capture());
            Map<String, Object> expected = new HashMap<>(Map.of(
                    "storageKey", "local",
                    "path", "/docs",
                    "scene", "fileList",
                    "reason", ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_ERROR.getMessage()));
            if (fileOrFolderName != null) {
                expected.put("fileOrFolderName", fileOrFolderName);
            }
            assertEquals(expected, detailCaptor.getValue());
        }

    }

    @Nested
    @DisplayName("事件委托")
    class EventDelegateTest {

        @Test
        @DisplayName("复制存储源时应委托命令服务复制密码规则")
        void onStorageSourceCopy_shouldDelegateToCommandService() {
            List<PasswordConfig> passwordConfigList = List.of(createPasswordConfig("/docs/**", "123456"));
            when(passwordConfigQueryService.findByStorageId(1)).thenReturn(passwordConfigList);

            passwordConfigService.onStorageSourceCopy(new StorageSourceCopyEvent(1, 2));

            verify(passwordConfigCommandService).copyToStorageId(2, passwordConfigList);
        }

    }

    private PasswordConfig createPasswordConfig(String expression, String password) {
        PasswordConfig passwordConfig = new PasswordConfig();
        passwordConfig.setStorageId(1);
        passwordConfig.setExpression(expression);
        passwordConfig.setPassword(password);
        passwordConfig.setDescription("测试密码规则");
        return passwordConfig;
    }

}