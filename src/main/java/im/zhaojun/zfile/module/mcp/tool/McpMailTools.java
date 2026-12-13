package im.zhaojun.zfile.module.mcp.tool;

import im.zhaojun.zfile.module.mail.model.entity.MailConfig;
import im.zhaojun.zfile.module.mail.model.enums.MailTemplateType;
import im.zhaojun.zfile.module.mail.model.request.TestMailRequest;
import im.zhaojun.zfile.module.mail.model.request.UpdateMailConfigRequest;
import im.zhaojun.zfile.module.mail.model.request.UpdateMailTemplateRequest;
import im.zhaojun.zfile.module.mail.service.MailConfigService;
import im.zhaojun.zfile.module.mail.service.MailDeliveryService;
import im.zhaojun.zfile.module.mail.service.MailTemplateService;
import im.zhaojun.zfile.module.mail.service.MailTestSendService;
import im.zhaojun.zfile.module.mcp.McpInput;
import im.zhaojun.zfile.module.mcp.McpToolDefinition;
import im.zhaojun.zfile.module.mcp.extension.McpToolContributor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.node.ObjectNode;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static im.zhaojun.zfile.module.mcp.McpInput.input;
import static im.zhaojun.zfile.module.mcp.McpInput.rejectUnexpectedFields;
import static im.zhaojun.zfile.module.mcp.McpInput.requireObject;
import static im.zhaojun.zfile.module.mcp.McpInput.requireString;
import static im.zhaojun.zfile.module.mcp.McpScope.ADMIN_READ;
import static im.zhaojun.zfile.module.mcp.McpScope.ADMIN_WRITE;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.ok;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.readTool;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.writeTool;

/**
 * 邮件 SMTP 配置、邮件模板与连通性/发信测试工具。
 */
@Component
@RequiredArgsConstructor
class McpMailTools implements McpToolContributor {

    private static final List<String> TEMPLATE_TYPES = Arrays.stream(MailTemplateType.values())
            .map(Enum::name)
            .toList();

    private static final McpInput SMTP_DRAFT_INPUT = input()
            .nonBlankString("host", "SMTP 服务器地址")
            .integer("port", "SMTP 端口", 1, 65535)
            .string("username", "SMTP 认证用户名")
            .string("password", "SMTP 认证密码（草稿模式不会借用库中已保存密码）")
            .nonBlankString("fromAddress", "发件人邮箱地址")
            .string("fromName", "发件人显示名称")
            .choice("securityMode", "加密方式，默认 STARTTLS", "NONE", "STARTTLS", "SSL_TLS")
            .integer("connectionTimeoutMs", "连接超时毫秒，默认 5000", 1000, 60000)
            .integer("readTimeoutMs", "读取超时毫秒，默认 10000", 1000, 120000)
            .integer("writeTimeoutMs", "写入超时毫秒，默认 10000", 1000, 120000)
            .requireNonEmpty();

    private static final McpInput MAIL_CONFIG_FIELDS = input()
            .string("host", "SMTP 服务器地址")
            .integer("port", "SMTP 端口", 1, 65535)
            .string("username", "SMTP 认证用户名")
            .string("password", "SMTP 认证密码")
            .bool("clearPassword", "是否清空已保存的 SMTP 密码")
            .string("fromAddress", "发件人邮箱地址")
            .string("fromName", "发件人显示名称")
            .choice("securityMode", "加密方式", "NONE", "STARTTLS", "SSL_TLS")
            .integer("connectionTimeoutMs", "连接超时毫秒", 1000, 60000)
            .integer("readTimeoutMs", "读取超时毫秒", 1000, 120000)
            .integer("writeTimeoutMs", "写入超时毫秒", 1000, 120000)
            .bool("passwordResetEnabled", "是否启用找回密码邮件")
            .bool("emailLoginEnabled", "是否启用邮箱验证码登录")
            .bool("registrationEmailVerificationEnabled", "是否启用注册邮箱验证")
            .requireNonEmpty();

    private static final McpInput MAIL_TEMPLATE_FIELDS = input()
            .nonBlankString("subject", "邮件主题模板")
            .nonBlankString("htmlContent", "HTML 正文模板")
            .string("textContent", "纯文本正文模板")
            .required("subject", "htmlContent");

    private final MailConfigService mailConfigService;

    private final MailTemplateService mailTemplateService;

    private final MailDeliveryService mailDeliveryService;

    private final MailTestSendService mailTestSendService;

    private final McpRequestBinding requestBinding;

    @Override
    public List<McpToolDefinition> tools() {
        return List.of(
                readTool("mail_get", "读取脱敏后的 SMTP 配置、邮件功能开关及全部邮件模板",
                        ADMIN_READ, input(), this::getMailConfig),
                writeTool("mail_config_update", "局部更新 SMTP 参数或邮件账号用途开关",
                        ADMIN_WRITE, input()
                                .object("fields", "要更新的邮件配置字段", MAIL_CONFIG_FIELDS)
                                .required("fields"),
                        this::updateMailConfig),
                writeTool("mail_template_update", "更新指定业务类型的邮件模板",
                        ADMIN_WRITE, input()
                                .choice("templateType", "邮件模板类型", TEMPLATE_TYPES)
                                .object("fields", "模板主题与正文内容", MAIL_TEMPLATE_FIELDS)
                                .required("templateType", "fields"),
                        this::updateMailTemplate),
                writeTool("mail_test_connection", "测试 SMTP 服务器连接。saved 使用已保存配置，draft 使用独立传入的 smtp 配置",
                        ADMIN_WRITE, input()
                                .choice("mode", "配置来源", "saved", "draft")
                                .object("smtp", "仅 draft 模式必填的独立 SMTP 配置", SMTP_DRAFT_INPUT)
                                .required("mode"),
                        this::testConnection),
                writeTool("mail_test_send", "发送测试邮件。saved 使用已保存配置，draft 使用独立传入的 smtp 配置",
                        ADMIN_WRITE, input()
                                .choice("mode", "配置来源", "saved", "draft")
                                .object("smtp", "仅 draft 模式必填的独立 SMTP 配置", SMTP_DRAFT_INPUT)
                                .nonBlankString("recipient", "测试收件人邮箱")
                                .string("templateSubject", "可选：自定义测试邮件主题模板")
                                .string("templateHtmlContent", "可选：自定义测试邮件 HTML 模板")
                                .string("templateTextContent", "可选：自定义测试邮件纯文本模板")
                                .required("mode", "recipient"),
                        this::testSend));
    }

    private Object getMailConfig(ObjectNode arguments) {
        return Map.of(
                "config", mailConfigService.getConfigResult(),
                "templates", Arrays.stream(MailTemplateType.values())
                        .map(mailTemplateService::getTemplateResult)
                        .toList());
    }

    private Object updateMailConfig(ObjectNode arguments) {
        UpdateMailConfigRequest request = requestBinding.validated(
                requireObject(arguments, "fields"), UpdateMailConfigRequest.class, "fields");
        mailConfigService.updateConfig(request);
        return ok();
    }

    private Object updateMailTemplate(ObjectNode arguments) {
        MailTemplateType templateType = MailTemplateType.valueOf(requireString(arguments, "templateType"));
        UpdateMailTemplateRequest request = requestBinding.validated(
                requireObject(arguments, "fields"), UpdateMailTemplateRequest.class, "fields");
        mailTemplateService.updateTemplate(templateType, request);
        return ok();
    }

    private Object testConnection(ObjectNode arguments) {
        Supplier<MailConfig> configSupplier = resolveMailConfigSupplier(arguments, true);
        mailDeliveryService.testConnection(configSupplier.get());
        return ok();
    }

    private Object testSend(ObjectNode arguments) {
        Supplier<MailConfig> configSupplier = resolveMailConfigSupplier(arguments, false);
        ObjectNode messageNode = arguments.deepCopy().without(List.of("mode", "smtp"));
        TestMailRequest request = requestBinding.validated(messageNode, TestMailRequest.class);
        mailTestSendService.testSend(request, configSupplier);
        return ok();
    }

    private Supplier<MailConfig> resolveMailConfigSupplier(ObjectNode arguments, boolean connectionOnly) {
        boolean draft = "draft".equals(requireString(arguments, "mode"));
        if (!draft) {
            if (connectionOnly) {
                rejectUnexpectedFields(arguments, "mode");
            } else {
                rejectUnexpectedFields(arguments, "mode", "recipient",
                        "templateSubject", "templateHtmlContent", "templateTextContent");
            }
            return mailConfigService::getConfig;
        }
        ObjectNode smtpNode = requireObject(arguments, "smtp");
        UpdateMailConfigRequest draftRequest = requestBinding.validated(smtpNode, UpdateMailConfigRequest.class, "smtp");
        return () -> mailConfigService.buildStandaloneDraft(draftRequest);
    }

}