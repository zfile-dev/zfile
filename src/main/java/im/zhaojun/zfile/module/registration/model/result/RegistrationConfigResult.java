package im.zhaojun.zfile.module.registration.model.result;

import lombok.Data;

@Data
public class RegistrationConfigResult {

    private Boolean registrationEnabled;

    private Boolean registrationEmailVerificationEnabled;

    private Boolean registrationInviteRequired;

    private Boolean registrationImageCaptchaEnabled;

    private Boolean registrationTurnstileEnabled;

    private String registrationTurnstileSiteKey;

    private Boolean registrationTurnstileSecretConfigured;

    private Integer registrationEmailCodeExpireMinutes;

    private Integer registrationEmailCodeResendSeconds;

    private Boolean mailConfigured;

}