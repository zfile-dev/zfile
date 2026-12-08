package im.zhaojun.zfile.module.mail.service;

import im.zhaojun.zfile.module.mail.model.entity.MailConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

@DisplayName("MailSenderFactory 单元测试")
class MailSenderFactoryTest {

    private final MailSenderFactory mailSenderFactory = new MailSenderFactory();

    @Test
    @DisplayName("用户名和密码完整时启用 SMTP 认证")
    void create_credentialsComplete_shouldEnableAuthentication() {
        MailConfig config = baseConfig();
        config.setUsername("mailer");
        config.setPassword("secret");

        JavaMailSenderImpl sender = mailSenderFactory.create(config);

        assertEquals("true", sender.getJavaMailProperties().getProperty("mail.smtp.auth"));
        assertEquals("mailer", sender.getUsername());
        assertEquals("secret", sender.getPassword());
    }

    @Test
    @DisplayName("用户名和密码留空时不启用 SMTP 认证")
    void create_credentialsBlank_shouldDisableAuthentication() {
        JavaMailSenderImpl sender = mailSenderFactory.create(baseConfig());

        assertEquals("false", sender.getJavaMailProperties().getProperty("mail.smtp.auth"));
        assertNull(sender.getUsername());
        assertNull(sender.getPassword());
    }

    private MailConfig baseConfig() {
        MailConfig config = new MailConfig();
        config.setHost("smtp.example.com");
        config.setPort(25);
        config.setConnectionTimeoutMs(5000);
        config.setReadTimeoutMs(10000);
        config.setWriteTimeoutMs(10000);
        return config;
    }

}