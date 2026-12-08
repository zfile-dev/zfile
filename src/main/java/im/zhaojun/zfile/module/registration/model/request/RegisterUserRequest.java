package im.zhaojun.zfile.module.registration.model.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class RegisterUserRequest {

    @NotBlank
    @Size(min = 2, max = 255)
    private String username;

    @Size(max = 255)
    private String nickname;

    @NotBlank
    @Size(max = 512)
    private String password;

    @NotBlank
    @Size(max = 512)
    private String confirmPassword;

    @Email
    @Size(max = 320)
    private String email;

    @Size(max = 16)
    private String emailCode;

    @Size(max = 64)
    private String inviteCode;

    @Size(max = 16)
    private String captchaCode;

    @Size(max = 64)
    private String captchaUUID;

    @Size(max = 4096)
    private String turnstileToken;

    @Size(max = 32)
    private String entry;

}