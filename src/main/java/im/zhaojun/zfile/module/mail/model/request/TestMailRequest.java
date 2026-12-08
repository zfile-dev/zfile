package im.zhaojun.zfile.module.mail.model.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class TestMailRequest extends UpdateMailConfigRequest {

    @Email
    @Size(max = 320)
    private String recipient;

    @Size(max = 255)
    private String templateSubject;

    @Size(max = 100000)
    private String templateHtmlContent;

    @Size(max = 20000)
    private String templateTextContent;

}