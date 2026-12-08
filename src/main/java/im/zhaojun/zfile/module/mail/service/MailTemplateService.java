package im.zhaojun.zfile.module.mail.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.mail.mapper.MailTemplateMapper;
import im.zhaojun.zfile.module.mail.model.entity.MailTemplate;
import im.zhaojun.zfile.module.mail.model.enums.MailTemplateType;
import im.zhaojun.zfile.module.mail.model.request.UpdateMailTemplateRequest;
import im.zhaojun.zfile.module.mail.model.result.MailTemplateResult;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 邮件模板管理。
 */
@Service
public class MailTemplateService {

    @Resource
    private MailTemplateMapper mailTemplateMapper;

    @Resource
    private AuditLogService auditLogService;

    /**
     * 获取指定类型邮件模板。
     *
     * @param   type
     *          模板类型
     * @return  邮件模板
     */
    public MailTemplateResult getTemplateResult(MailTemplateType type) {
        MailTemplate template = getTemplate(type);
        MailTemplateResult result = new MailTemplateResult();
        result.setType(template.getType());
        result.setSubject(template.getSubject());
        result.setHtmlContent(template.getHtmlContent());
        result.setTextContent(template.getTextContent());
        return result;
    }

    /**
     * 更新指定类型邮件模板。
     *
     * @param   type
     *          模板类型
     * @param   request
     *          模板内容
     */
    public void updateTemplate(MailTemplateType type, UpdateMailTemplateRequest request) {
        validate(type, request.getSubject(), request.getHtmlContent());
        MailTemplate template = getTemplate(type);
        List<Map<String, Object>> changes = new ArrayList<>();
        AuditValueFormatter.addChange(changes, "subject", template.getSubject(), request.getSubject().trim());
        AuditValueFormatter.addChange(changes, "htmlContent", template.getHtmlContent(), request.getHtmlContent());
        AuditValueFormatter.addChange(changes, "textContent", template.getTextContent(), request.getTextContent());
        template.setSubject(request.getSubject().trim());
        template.setHtmlContent(request.getHtmlContent());
        template.setTextContent(request.getTextContent());
        template.setUpdateTime(new Date());
        mailTemplateMapper.updateById(template);
        auditLogService.success(AuditLogActionEnum.MAIL_TEMPLATE_UPDATE, "MAIL_TEMPLATE", type,
                type.name(), "更新邮件模板", AuditValueFormatter.buildChangeDetail(changes));
    }

    /**
     * 获取指定类型邮件模板实体。
     *
     * @param   type
     *          模板类型
     * @return  邮件模板实体
     */
    public MailTemplate getTemplate(MailTemplateType type) {
        MailTemplate template = mailTemplateMapper.selectOne(Wrappers.<MailTemplate>lambdaQuery()
                .eq(MailTemplate::getType, type));
        if (template == null) {
            throw new BizException(ErrorCode.BIZ_MAIL_TEMPLATE_INVALID);
        }
        return template;
    }

    private void validate(MailTemplateType type, String subject, String htmlContent) {
        if (!htmlContent.contains(type.getRequiredVariable())
                || subject.contains("\r") || subject.contains("\n")) {
            throw new BizException(ErrorCode.BIZ_MAIL_TEMPLATE_INVALID);
        }
    }

}