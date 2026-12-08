package im.zhaojun.zfile.module.mail.model.result;

import im.zhaojun.zfile.module.mail.model.enums.MailTemplateType;
import lombok.Data;

@Data
public class MailTemplateResult {

    private MailTemplateType type;

    private String subject;

    private String htmlContent;

    private String textContent;

}