package im.zhaojun.zfile.module.mail.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.mail.mapper.MailConfigMapper;
import im.zhaojun.zfile.module.mail.model.entity.MailConfig;
import im.zhaojun.zfile.module.mail.model.enums.MailSecurityMode;
import im.zhaojun.zfile.module.mail.model.request.UpdateMailConfigRequest;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@DisplayName("MailConfigService 单元测试")
class MailConfigServiceTest {

    @Mock
    private MailConfigMapper mailConfigMapper;

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private AuditLogService auditLogService;

    @InjectMocks
    private MailConfigService mailConfigService;

    @Test
    @DisplayName("密码留空时应保留已保存密码")
    void merge_blankPassword_shouldKeepExistingPassword() {
        when(mailConfigMapper.selectById(1)).thenReturn(existingConfig());
        UpdateMailConfigRequest request = new UpdateMailConfigRequest();
        request.setHost("smtp.new.example.com");

        MailConfig result = mailConfigService.merge(request);

        assertEquals("smtp.new.example.com", result.getHost());
        assertEquals("saved-secret", result.getPassword());
    }

    @Test
    @DisplayName("显式清空密码时不应保留旧值")
    void merge_clearPassword_shouldRemoveExistingPassword() {
        when(mailConfigMapper.selectById(1)).thenReturn(existingConfig());
        UpdateMailConfigRequest request = new UpdateMailConfigRequest();
        request.setClearPassword(true);

        MailConfig result = mailConfigService.merge(request);

        assertNull(result.getPassword());
    }

    @Test
    @DisplayName("用户名留空时应关闭认证并清除密码")
    void merge_blankUsername_shouldClearPassword() {
        when(mailConfigMapper.selectById(1)).thenReturn(existingConfig());
        UpdateMailConfigRequest request = new UpdateMailConfigRequest();
        request.setUsername("");

        MailConfig result = mailConfigService.merge(request);

        assertEquals("", result.getUsername());
        assertNull(result.getPassword());
    }

    @Test
    @DisplayName("合并时不修正 SMTP 普通字段")
    void merge_fieldsWithSpaces_preservesOriginalValues() {
        when(mailConfigMapper.selectById(1)).thenReturn(existingConfig());
        UpdateMailConfigRequest request = new UpdateMailConfigRequest();
        request.setHost(" smtp.example.com ");
        request.setUsername(" mailer ");
        request.setFromAddress(" mailer@example.com ");
        request.setFromName(" ZFile ");

        MailConfig result = mailConfigService.merge(request);

        assertEquals(" smtp.example.com ", result.getHost());
        assertEquals(" mailer ", result.getUsername());
        assertEquals(" mailer@example.com ", result.getFromAddress());
        assertEquals(" ZFile ", result.getFromName());
    }

    @Test
    @DisplayName("保存邮件设置时应同步邮箱找回密码开关")
    void updateConfig_passwordResetEnabled_shouldUpdateSystemConfig() {
        when(mailConfigMapper.selectById(1)).thenReturn(existingConfig());
        UpdateMailConfigRequest request = new UpdateMailConfigRequest();
        request.setPasswordResetEnabled(true);
        request.setPassword("new-secret");
        when(mailConfigMapper.updateById(org.mockito.ArgumentMatchers.any(MailConfig.class))).thenReturn(1);

        mailConfigService.updateConfig(request);

        ArgumentCaptor<SystemConfigDTO> captor = ArgumentCaptor.forClass(SystemConfigDTO.class);
        verify(systemConfigService).updateSystemConfig(captor.capture());
        assertEquals(true, captor.getValue().getPasswordResetEnabled());
        assertNull(captor.getValue().getRegistrationEnabled());

        ArgumentCaptor<Object> detailCaptor = ArgumentCaptor.forClass(Object.class);
        verify(auditLogService).success(eq(AuditLogActionEnum.MAIL_CONFIG_UPDATE), eq("MAIL_CONFIG"), eq(1),
                eq("SMTP 邮件配置"), eq("更新 SMTP 邮件配置"), detailCaptor.capture());
        String detailText = detailCaptor.getValue().toString();
        assertTrue(detailText.contains("password"));
        assertTrue(detailText.contains("***"));
        assertFalse(detailText.contains("saved-secret"));
        assertFalse(detailText.contains("new-secret"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("邮件页单独保存注册邮箱验证策略，停用时允许发信配置缺失")
    void updateRegistrationEmailPolicy(boolean enabled) {
        UpdateMailConfigRequest request = new UpdateMailConfigRequest();
        request.setRegistrationEmailVerificationEnabled(enabled);
        if (enabled) {
            SystemConfigDTO current = new SystemConfigDTO();
            current.setRegistrationEnabled(true);
            when(systemConfigService.getSystemConfig()).thenReturn(current);
        }
        when(mailConfigMapper.selectById(1)).thenReturn(enabled ? existingConfig() : new MailConfig());

        mailConfigService.updateConfig(request);

        ArgumentCaptor<SystemConfigDTO> update = ArgumentCaptor.forClass(SystemConfigDTO.class);
        verify(systemConfigService).updateSystemConfig(update.capture());
        assertEquals(enabled, update.getValue().getRegistrationEmailVerificationEnabled());
        assertNull(update.getValue().getRegistrationEnabled());
        assertNull(update.getValue().getPasswordResetEnabled());
        assertNull(update.getValue().getEmailLoginEnabled());
        verify(mailConfigMapper, never()).updateById(any(MailConfig.class));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("开放注册或 SMTP 条件缺失时拒绝启用注册邮箱验证")
    void enablingRegistrationEmailRequiresRegistrationAndSmtp(boolean registrationOpen) {
        SystemConfigDTO current = new SystemConfigDTO();
        current.setRegistrationEnabled(registrationOpen);
        when(systemConfigService.getSystemConfig()).thenReturn(current);
        if (registrationOpen) {
            when(mailConfigMapper.selectById(1)).thenReturn(new MailConfig());
        }
        UpdateMailConfigRequest request = new UpdateMailConfigRequest();
        request.setRegistrationEmailVerificationEnabled(true);

        BizException error = assertThrows(BizException.class, () -> mailConfigService.updateConfig(request));

        ErrorCode expected = registrationOpen ? ErrorCode.BIZ_MAIL_CONFIG_INVALID : ErrorCode.BIZ_REGISTRATION_DISABLED;
        assertEquals(expected.getCode(), error.getCode());
        verify(systemConfigService, never()).updateSystemConfig(any(SystemConfigDTO.class));
    }

    private MailConfig existingConfig() {
        MailConfig config = new MailConfig();
        config.setId(1);
        config.setHost("smtp.example.com");
        config.setPort(587);
        config.setUsername("mailer");
        config.setPassword("saved-secret");
        config.setFromAddress("mailer@example.com");
        config.setFromName("ZFile");
        config.setSecurityMode(MailSecurityMode.STARTTLS);
        config.setConnectionTimeoutMs(5000);
        config.setReadTimeoutMs(10000);
        config.setWriteTimeoutMs(10000);
        return config;
    }

}