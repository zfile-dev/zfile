package im.zhaojun.zfile.module.mail.service;

import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.mail.model.entity.MailConfig;
import im.zhaojun.zfile.module.mail.model.enums.MailSecurityMode;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Properties;

/**
 * 根据数据库配置创建 SMTP 客户端。
 */
@Component
public class MailSenderFactory {

    /**
     * 创建 SMTP 客户端。
     *
     * @param   config
     *          邮件服务配置
     * @return  SMTP 客户端
     */
    public JavaMailSenderImpl create(MailConfig config) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(config.getHost());
        sender.setPort(config.getPort());
        sender.setDefaultEncoding(StandardCharsets.UTF_8.name());
        boolean authEnabled = StringUtils.isNotBlank(config.getUsername())
                && StringUtils.isNotBlank(config.getPassword());
        if (authEnabled) {
            sender.setUsername(config.getUsername());
            sender.setPassword(config.getPassword());
        }

        Properties properties = sender.getJavaMailProperties();
        properties.put("mail.transport.protocol", "smtp");
        properties.put("mail.smtp.auth", Boolean.toString(authEnabled));
        properties.put("mail.smtp.connectiontimeout", config.getConnectionTimeoutMs().toString());
        properties.put("mail.smtp.timeout", config.getReadTimeoutMs().toString());
        properties.put("mail.smtp.writetimeout", config.getWriteTimeoutMs().toString());
        MailSecurityMode securityMode = config.getSecurityMode();
        properties.put("mail.smtp.starttls.enable", Boolean.toString(securityMode == MailSecurityMode.STARTTLS));
        properties.put("mail.smtp.starttls.required", Boolean.toString(securityMode == MailSecurityMode.STARTTLS));
        properties.put("mail.smtp.ssl.enable", Boolean.toString(securityMode == MailSecurityMode.SSL_TLS));
        return sender;
    }

}