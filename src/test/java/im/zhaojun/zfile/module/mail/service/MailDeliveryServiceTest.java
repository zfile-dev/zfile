package im.zhaojun.zfile.module.mail.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.mail.model.entity.MailConfig;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.io.OutputStream;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("MailDeliveryService 单元测试")
class MailDeliveryServiceTest {

    @Mock
    private MailConfigService mailConfigService;

    @Mock
    private MailTemplateService mailTemplateService;

    @Mock
    private MailSenderFactory mailSenderFactory;

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private JavaMailSenderImpl sender;

    @InjectMocks
    private MailDeliveryService mailDeliveryService;

    @Test
    @DisplayName("发送纯文本和 HTML 正文时应创建 multipart 邮件")
    void sendTestMail_alternativeTexts_shouldUseMultipartMessage() throws Exception {
        MailConfig config = new MailConfig();
        config.setFromAddress("sender@example.com");
        config.setFromName("ZFile");
        SystemConfigDTO systemConfig = new SystemConfigDTO();
        systemConfig.setSiteName("演示站点");
        systemConfig.setRegistrationEmailCodeExpireMinutes(12);
        MimeMessage message = new MimeMessage(Session.getInstance(new Properties()));
        when(systemConfigService.getSystemConfig()).thenReturn(systemConfig);
        when(mailSenderFactory.create(config)).thenReturn(sender);
        when(sender.createMimeMessage()).thenReturn(message);

        mailDeliveryService.sendTestMail(config, "recipient@example.com",
                "{{siteName}} 注册验证码",
                "<p>验证码：{{code}}，{{expireMinutes}} 分钟内有效。</p>",
                "验证码：{{code}}，{{expireMinutes}} 分钟内有效。");

        ArgumentCaptor<MimeMessage> messageCaptor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(sender).send(messageCaptor.capture());
        messageCaptor.getValue().writeTo(OutputStream.nullOutputStream());
        assertEquals("演示站点 注册验证码", messageCaptor.getValue().getSubject());
        assertTrue(messageCaptor.getValue().isMimeType("multipart/*"));
        verify(mailConfigService).validate(config);
    }

    @Test
    @DisplayName("SMTP 连接测试失败时返回脱敏消息并保留原始原因")
    void testConnection_failure_shouldKeepCause() throws Exception {
        MailConfig config = new MailConfig();
        MessagingException cause = new MessagingException("auth failed password=secret-value");
        when(mailSenderFactory.create(config)).thenReturn(sender);
        doThrow(cause).when(sender).testConnection();

        BizException exception = assertThrows(BizException.class, () -> mailDeliveryService.testConnection(config));

        assertEquals(ErrorCode.BIZ_MAIL_TEST_FAILED.getCode(), exception.getCode());
        assertEquals("SMTP 连接失败: auth failed password=***", exception.getMessage());
        assertSame(cause, exception.getCause());
    }

    @Test
    @DisplayName("邮件发送失败时保留原始原因")
    void sendTestMail_failure_shouldKeepCause() throws Exception {
        MailConfig config = new MailConfig();
        config.setFromAddress("sender@example.com");
        SystemConfigDTO systemConfig = new SystemConfigDTO();
        systemConfig.setRegistrationEmailCodeExpireMinutes(12);
        MailSendException cause = new MailSendException("relay denied");
        when(systemConfigService.getSystemConfig()).thenReturn(systemConfig);
        when(mailSenderFactory.create(config)).thenReturn(sender);
        when(sender.createMimeMessage()).thenReturn(new MimeMessage(Session.getInstance(new Properties())));
        doThrow(cause).when(sender).send(any(MimeMessage.class));

        BizException exception = assertThrows(BizException.class, () -> mailDeliveryService.sendTestMail(config,
                "recipient@example.com", "标题", "<p>正文</p>", "正文"));

        assertEquals(ErrorCode.BIZ_MAIL_TEST_FAILED.getCode(), exception.getCode());
        assertSame(cause, exception.getCause());
    }

}