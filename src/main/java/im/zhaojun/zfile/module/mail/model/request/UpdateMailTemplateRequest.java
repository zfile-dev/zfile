package im.zhaojun.zfile.module.mail.model.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class UpdateMailTemplateRequest {

    @NotBlank
    @Size(max = 255)
    private String subject;

    @NotBlank
    @Size(max = 100000)
    private String htmlContent;

    @Size(max = 20000)
    private String textContent;

}