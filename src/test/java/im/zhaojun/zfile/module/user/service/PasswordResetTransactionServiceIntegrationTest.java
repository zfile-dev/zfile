package im.zhaojun.zfile.module.user.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import im.zhaojun.zfile.core.config.mybatis.MyDatabaseIdProvider;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.service.SystemConfigLoader;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.mail.service.MailDeliveryService;
import im.zhaojun.zfile.module.registration.service.EmailCodeEngine;
import im.zhaojun.zfile.module.registration.service.RegistrationConfigService;
import im.zhaojun.zfile.module.registration.service.VerificationCodeHasher;
import im.zhaojun.zfile.module.user.mapper.AccountEmailCodeMapper;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.enums.AccountEmailCodePurpose;
import im.zhaojun.zfile.module.user.util.PasswordVerifyUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verifyNoInteractions;

@SpringBootTest(classes = PasswordResetTransactionServiceIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@DisplayName("PasswordResetTransactionService 数据库写入集成测试")
class PasswordResetTransactionServiceIntegrationTest {

    private static final int USER_ID = 98003;

    private static final String EMAIL = "user@example.com";

    private static final PasswordPolicyService.PreparedPassword PREPARED =
            new PasswordPolicyService.PreparedPassword("old-hash", "new-hash", new Date(), "[]");

    @Autowired
    private PasswordResetTransactionService service;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private AccountEmailCodeMapper codeMapper;

    @MockitoBean
    private PasswordPolicyService passwordPolicyService;

    @MockitoBean
    private AuditLogService auditLogService;

    @MockitoBean
    private VerificationCodeHasher verificationCodeHasher;

    @MockitoBean
    private MailDeliveryService mailDeliveryService;

    @MockitoBean
    private RegistrationConfigService registrationConfigService;

    @MockitoBean
    private SystemConfigLoader systemConfigLoader;

    @MockitoBean
    private ExternalAccountPolicy externalAccountPolicy;

    private EmailCodeEngine.VerifiedCode verifiedCode;

    @BeforeEach
    void setUp() {
        User user = new User();
        user.setId(USER_ID);
        user.setUsername("password-reset-transaction");
        user.setEnable(true);
        user.setEmail(EMAIL);
        user.setEmailVerified(true);
        user.setPassword("old-hash");
        user.setSalt("old-salt");
        userMapper.insert(user);
        Date now = new Date();
        codeMapper.upsertPending(AccountEmailCodePurpose.RESET_PASSWORD, USER_ID, EMAIL, "send-token",
                "code-hash", "code-salt", new Date(now.getTime() + 60_000L), "127.0.0.1", now);
        codeMapper.activate(AccountEmailCodePurpose.RESET_PASSWORD, USER_ID, "send-token");
        verifiedCode = new EmailCodeEngine.VerifiedCode(
                codeMapper.find(AccountEmailCodePurpose.RESET_PASSWORD, USER_ID).getId(), "send-token", EMAIL);
    }

    @AfterEach
    void tearDown() {
        userMapper.deleteById(USER_ID);
        codeMapper.deleteById(verifiedCode.id());
    }

    @Test
    @DisplayName("邮箱未变时写入密码字段并消费验证码")
    void reset_emailUnchanged_shouldPersistPasswordAndConsumeCode() {
        stubApply(false);

        assertEquals(USER_ID, service.reset(USER_ID, verifiedCode, PREPARED));

        User stored = userMapper.selectById(USER_ID);
        assertEquals("new-hash", stored.getPassword());
        assertEquals(PasswordVerifyUtils.NO_SALT, stored.getSalt());
        assertEquals("[]", stored.getPasswordHistory());
        assertEquals(PREPARED.updateTime(), stored.getPasswordUpdateTime());
        assertEquals(EMAIL, stored.getEmail());
        assertEquals("CONSUMED", codeMapper.find(AccountEmailCodePurpose.RESET_PASSWORD, USER_ID).getStatus());
    }

    @Test
    @DisplayName("读取用户后邮箱再变化时写入失败，密码和验证码消费一起回滚")
    void reset_emailChangedBeforeWrite_shouldRejectAndRollbackConsumption() {
        stubApply(true);

        BizException exception = assertThrows(BizException.class,
                () -> service.reset(USER_ID, verifiedCode, PREPARED));

        assertEquals(ErrorCode.BIZ_EMAIL_CODE_INVALID.getCode(), exception.getCode());
        assertEquals("old-hash", userMapper.selectById(USER_ID).getPassword());
        assertEquals("ACTIVE", codeMapper.find(AccountEmailCodePurpose.RESET_PASSWORD, USER_ID).getStatus());
        verifyNoInteractions(auditLogService);
    }

    private void stubApply(boolean changeEmailBeforeWrite) {
        doAnswer(invocation -> {
            User current = invocation.getArgument(0);
            current.setPassword("new-hash");
            current.setSalt(PasswordVerifyUtils.NO_SALT);
            current.setPasswordHistory("[]");
            current.setPasswordUpdateTime(PREPARED.updateTime());
            if (changeEmailBeforeWrite) {
                // 在读取和写入之间改变数据库状态，验证写入条件，而非依赖 SQLite 的事务串行性。
                userMapper.update(null, Wrappers.<User>lambdaUpdate()
                        .eq(User::getId, USER_ID).set(User::getEmail, "new@example.com"));
            }
            return null;
        }).when(passwordPolicyService).apply(any(User.class), eq(PREPARED));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan(basePackageClasses = UserMapper.class)
    @Import({DataSourceBeanPostProcessor.class, MyDatabaseIdProvider.class,
            PasswordResetTransactionService.class, AccountEmailCodeService.class, EmailCodeEngine.class})
    static class TestApplication {

    }

}