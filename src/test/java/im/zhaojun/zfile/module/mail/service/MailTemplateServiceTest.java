package im.zhaojun.zfile.module.mail.service;

import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.mail.mapper.MailTemplateMapper;
import im.zhaojun.zfile.module.mail.model.entity.MailTemplate;
import im.zhaojun.zfile.module.mail.model.enums.MailTemplateType;
import im.zhaojun.zfile.module.mail.model.request.UpdateMailTemplateRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("MailTemplateService 单元测试")
class MailTemplateServiceTest {

    @Mock
    private MailTemplateMapper mailTemplateMapper;

    @Mock
    private AuditLogService auditLogService;

    @InjectMocks
    private MailTemplateService mailTemplateService;

    @Test
    @DisplayName("更新模板应记录字段级变更")
    void updateTemplate_changedFields_shouldRecordAuditDetail() {
        MailTemplate template = new MailTemplate();
        template.setId(1);
        template.setType(MailTemplateType.REGISTER_CODE);
        template.setSubject("旧主题");
        template.setHtmlContent("旧内容 {{code}}");
        template.setTextContent("旧文本");
        when(mailTemplateMapper.selectOne(any())).thenReturn(template);

        UpdateMailTemplateRequest request = new UpdateMailTemplateRequest();
        request.setSubject("新主题");
        request.setHtmlContent("新内容 {{code}}");
        request.setTextContent("新文本");

        mailTemplateService.updateTemplate(MailTemplateType.REGISTER_CODE, request);

        verify(mailTemplateMapper).updateById(template);
        ArgumentCaptor<Object> detailCaptor = ArgumentCaptor.forClass(Object.class);
        verify(auditLogService).success(eq(AuditLogActionEnum.MAIL_TEMPLATE_UPDATE), eq("MAIL_TEMPLATE"),
                eq(MailTemplateType.REGISTER_CODE), eq("REGISTER_CODE"), eq("更新邮件模板"),
                detailCaptor.capture());
        String detailText = detailCaptor.getValue().toString();
        assertTrue(detailText.contains("subject"));
        assertTrue(detailText.contains("htmlContent"));
        assertTrue(detailText.contains("textContent"));
        assertTrue(detailText.contains("旧主题"));
        assertTrue(detailText.contains("新主题"));
    }

}