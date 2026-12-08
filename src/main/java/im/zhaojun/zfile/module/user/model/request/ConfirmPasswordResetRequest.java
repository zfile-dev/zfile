package im.zhaojun.zfile.module.user.model.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ConfirmPasswordResetRequest {

    @NotBlank
    @Size(max = 320)
    private String identifier;

    @NotBlank
    @Size(max = 16)
    private String code;

    @NotBlank
    @Size(max = 512)
    private String password;

    @NotBlank
    @Size(max = 512)
    private String confirmPassword;

    @Size(max = 32)
    private String entry;

}