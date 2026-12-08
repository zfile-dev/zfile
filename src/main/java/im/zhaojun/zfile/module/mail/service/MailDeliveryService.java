package im.zhaojun.zfile.module.mail.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.ExceptionMessageUtils;
import im.zhaojun.zfile.core.util.HtmlTemplateUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.mail.model.entity.MailConfig;
import im.zhaojun.zfile.module.mail.model.entity.MailTemplate;
import im.zhaojun.zfile.module.mail.model.enums.MailTemplateType;
import jakarta.annotation.Resource;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * 邮件连接测试与发送服务。
 */
@Slf4j
@Service
public class MailDeliveryService {

    private static final String TEST_REGISTER_CODE = "123456";

    private static final int DEFAULT_TEST_EXPIRE_MINUTES = 10;

    @Resource
    private MailConfigService mailConfigService;

    @Resource
    private MailTemplateService mailTemplateService;

    @Resource
    private MailSenderFactory mailSenderFactory;

    @Resource
    private SystemConfigService systemConfigService;

    /**
     * 测试 SMTP 连接和认证。
     *
     * @param   config
     *          待测试配置
     */
    public void testConnection(MailConfig config) {
        mailConfigService.validate(config);
        long start = System.currentTimeMillis();
        try {
            mailSenderFactory.create(config).testConnection();
            log.info("SMTP 连接测试成功，host: {}, port: {}, costMs: {}",
                    config.getHost(), config.getPort(), System.currentTimeMillis() - start);
        } catch (Exception e) {
            log.warn("SMTP 连接测试失败，host: {}, port: {}, error: {}",
                    config.getHost(), config.getPort(), e.getClass().getSimpleName());
            throw new BizException(ErrorCode.BIZ_MAIL_TEST_FAILED, "SMTP 连接失败: " + safeMessage(e), e);
        }
    }

    /**
     * 发送测试邮件。
     *
     * @param   config
     *          待测试配置
     * @param   recipient
     *          测试收件人
     * @param   templateSubject
     *          当前编辑的模板标题
     * @param   templateHtmlContent
     *          当前编辑的 HTML 正文
     * @param   templateTextContent
     *          当前编辑的纯文本正文
     */
    public void sendTestMail(MailConfig config, String recipient, String templateSubject,
                             String templateHtmlContent, String templateTextContent) {
        mailConfigService.validate(config);
        if (StringUtils.isBlank(recipient)) {
            throw new BizException(ErrorCode.BIZ_MAIL_CONFIG_INVALID);
        }
        SystemConfigDTO systemConfig = systemConfigService.getSystemConfig();
        Integer configuredExpireMinutes = systemConfig.getRegistrationEmailCodeExpireMinutes();
        int expireMinutes = configuredExpireMinutes == null
                ? DEFAULT_TEST_EXPIRE_MINUTES : configuredExpireMinutes;
        MailTemplate template = buildTestTemplate(
                templateSubject, templateHtmlContent, templateTextContent);
        renderAndSendCode(config, recipient, TEST_REGISTER_CODE, expireMinutes, systemConfig, template);
    }

    /**
     * 发送邮箱安全验证码。
     *
     * @param   recipient
     *          收件邮箱
     * @param   code
     *          验证码
     * @param   expireMinutes
     *          有效期分钟数
     * @param   type
     *          邮件模板类型
     */
    public void sendCode(String recipient, String code, int expireMinutes, MailTemplateType type) {
        MailConfig config = mailConfigService.getConfig();
        mailConfigService.validate(config);
        renderAndSendCode(config, recipient, code, expireMinutes,
                systemConfigService.getSystemConfig(), mailTemplateService.getTemplate(type));
    }

    private void renderAndSendCode(MailConfig config, String recipient, String code,
                                   int expireMinutes, SystemConfigDTO systemConfig,
                                   MailTemplate template) {
        Map<String, String> variables = HtmlTemplateUtils.variables()
                .putEscaped("siteName", systemConfig.getSiteName())
                .putEscaped("code", code)
                .putEscaped("expireMinutes", Integer.toString(expireMinutes))
                .putEscaped("email", recipient)
                .build();
        Map<String, String> plainVariables = HtmlTemplateUtils.variables()
                .putRaw("siteName", singleLine(systemConfig.getSiteName()))
                .putRaw("code", code)
                .putRaw("expireMinutes", Integer.toString(expireMinutes))
                .putRaw("email", recipient)
                .build();
        String subject = HtmlTemplateUtils.render(template.getSubject(), plainVariables);
        String html = HtmlTemplateUtils.render(template.getHtmlContent(), variables);
        String text = HtmlTemplateUtils.render(template.getTextContent(), plainVariables);
        send(config, recipient, subject, text, html);
    }

    private MailTemplate buildTestTemplate(String subject, String htmlContent, String textContent) {
        if (StringUtils.isBlank(subject) || StringUtils.isBlank(htmlContent)) {
            return mailTemplateService.getTemplate(MailTemplateType.REGISTER_CODE);
        }
        MailTemplate template = new MailTemplate();
        template.setSubject(subject);
        template.setHtmlContent(htmlContent);
        template.setTextContent(textContent);
        return template;
    }

    private void send(MailConfig config, String recipient, String subject, String text, String html) {
        long start = System.currentTimeMillis();
        try {
            JavaMailSenderImpl sender = mailSenderFactory.create(config);
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(config.getFromAddress(), config.getFromName());
            helper.setTo(recipient);
            helper.setSubject(subject);
            helper.setText(StringUtils.isBlank(text) ? "请使用支持 HTML 的邮件客户端查看此邮件。" : text, html);
            sender.send(message);
            log.info("邮件发送成功，recipientDomain: {}, costMs: {}",
                    recipientDomain(recipient), System.currentTimeMillis() - start);
        } catch (Exception e) {
            log.warn("邮件发送失败，recipientDomain: {}, error: {}",
                    recipientDomain(recipient), e.getClass().getSimpleName());
            throw new BizException(ErrorCode.BIZ_MAIL_TEST_FAILED, "邮件发送失败: " + safeMessage(e), e);
        }
    }

    private String recipientDomain(String recipient) {
        int index = recipient == null ? -1 : recipient.lastIndexOf('@');
        return index < 0 ? "invalid" : recipient.substring(index + 1);
    }

    private String safeMessage(Exception e) {
        return ExceptionMessageUtils.messageOrTypeName(e).replaceAll("(?i)(password|secret|token)=[^,;\\s]+", "$1=***");
    }

    private String singleLine(String value) {
        return value == null ? "" : value.replace('\r', ' ').replace('\n', ' ');
    }

}