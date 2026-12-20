package im.zhaojun.zfile.module.registration.model.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class UpdateRegistrationConfigRequest {

    private Boolean registrationEnabled;

    private Boolean registrationEmailVerificationEnabled;

    private Boolean registrationInviteRequired;

    private Boolean registrationImageCaptchaEnabled;

    private Boolean registrationTurnstileEnabled;

    @Size(max = 255)
    private String registrationTurnstileSiteKey;

    @Size(max = 255)
    private String registrationTurnstileSecretKey;

    private Boolean clearRegistrationTurnstileSecretKey;

    @Size(max = 2048)
    private String registrationTurnstileToken;

    @Min(5)
    @Max(30)
    private Integer registrationEmailCodeExpireMinutes;

    @Min(30)
    @Max(300)
    private Integer registrationEmailCodeResendSeconds;

}