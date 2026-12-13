package im.zhaojun.zfile.module.mail.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.module.mail.service.MailTestSendService;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.mail.model.entity.MailConfig;
import im.zhaojun.zfile.module.mail.model.enums.MailTemplateType;
import im.zhaojun.zfile.module.mail.model.request.TestMailRequest;
import im.zhaojun.zfile.module.mail.model.request.UpdateMailConfigRequest;
import im.zhaojun.zfile.module.mail.model.request.UpdateMailTemplateRequest;
import im.zhaojun.zfile.module.mail.model.result.MailConfigResult;
import im.zhaojun.zfile.module.mail.model.result.MailTemplateResult;
import im.zhaojun.zfile.module.mail.service.MailConfigService;
import im.zhaojun.zfile.module.mail.service.MailDeliveryService;
import im.zhaojun.zfile.module.mail.service.MailTemplateService;
import im.zhaojun.zfile.module.user.service.login.PasswordTransferCryptoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PathVariable;

@Tag(name = "邮件服务管理")
@RestController
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin/mail")
@RequiredArgsConstructor
public class AdminMailController {

    private final MailConfigService mailConfigService;

    private final MailTestSendService mailTestSendService;

    private final MailDeliveryService mailDeliveryService;

    private final MailTemplateService mailTemplateService;

    private final PasswordTransferCryptoService passwordTransferCryptoService;

    /**
     * 获取邮件服务配置。
     *
     * @return  邮件服务配置
     */
    @GetMapping("/config")
    @Operation(summary = "获取邮件服务配置")
    public AjaxJson<MailConfigResult> getConfig() {
        return AjaxJson.getSuccessData(mailConfigService.getConfigResult());
    }

    /**
     * 保存邮件服务配置。
     *
     * @param   request
     *          邮件服务配置
     * @return  空成功响应
     */
    @PutMapping("/config")
    @DemoDisable
    @Operation(summary = "保存邮件服务配置")
    public AjaxJson<Void> updateConfig(@Valid @RequestBody UpdateMailConfigRequest request) {
        request.setPassword(passwordTransferCryptoService.decryptIfEncrypted(request.getPassword()));
        mailConfigService.updateConfig(request);
        return AjaxJson.getSuccess();
    }

    /**
     * 测试 SMTP 连接。
     *
     * @param   request
     *          待测试配置
     * @return  空成功响应
     */
    @PostMapping("/test-connection")
    @DemoDisable
    @Operation(summary = "测试 SMTP 连接")
    public AjaxJson<Void> testConnection(@Valid @RequestBody TestMailRequest request) {
        request.setPassword(passwordTransferCryptoService.decryptIfEncrypted(request.getPassword()));
        MailConfig config = mailConfigService.merge(request);
        mailDeliveryService.testConnection(config);
        return AjaxJson.getSuccess("连接成功");
    }

    /**
     * 发送测试邮件。
     *
     * @param   request
     *          待测试配置和收件人
     * @return  空成功响应
     */
    @PostMapping("/test-send")
    @DemoDisable
    @Operation(summary = "发送测试邮件")
    public AjaxJson<Void> testSend(@Valid @RequestBody TestMailRequest request) {
        mailTestSendService.testSend(request, () -> {
            request.setPassword(passwordTransferCryptoService.decryptIfEncrypted(request.getPassword()));
            return mailConfigService.merge(request);
        });
        return AjaxJson.getSuccess("测试邮件已发送");
    }

    /**
     * 获取指定类型邮件模板。
     *
     * @param   type
     *          模板类型
     * @return  邮件模板
     */
    @GetMapping("/templates/{type}")
    @Operation(summary = "获取指定类型邮件模板")
    public AjaxJson<MailTemplateResult> getTemplate(@PathVariable MailTemplateType type) {
        return AjaxJson.getSuccessData(mailTemplateService.getTemplateResult(type));
    }

    /**
     * 更新指定类型邮件模板。
     *
     * @param   type
     *          模板类型
     * @param   request
     *          模板内容
     * @return  空成功响应
     */
    @PutMapping("/templates/{type}")
    @DemoDisable
    @Operation(summary = "更新指定类型邮件模板")
    public AjaxJson<Void> updateTemplate(@PathVariable MailTemplateType type,
                                         @Valid @RequestBody UpdateMailTemplateRequest request) {
        mailTemplateService.updateTemplate(type, request);
        return AjaxJson.getSuccess();
    }

}