package im.zhaojun.zfile.module.mail.model.request;

import im.zhaojun.zfile.module.mail.model.enums.MailSecurityMode;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class UpdateMailConfigRequest {

    @Size(max = 255)
    private String host;

    @Min(1)
    @Max(65535)
    private Integer port;

    @Size(max = 320)
    private String username;

    private String password;

    private Boolean clearPassword;

    @Email
    @Size(max = 320)
    private String fromAddress;

    @Size(max = 255)
    private String fromName;

    private MailSecurityMode securityMode;

    @Min(1000)
    @Max(60000)
    private Integer connectionTimeoutMs;

    @Min(1000)
    @Max(120000)
    private Integer readTimeoutMs;

    @Min(1000)
    @Max(120000)
    private Integer writeTimeoutMs;

    private Boolean passwordResetEnabled;

    private Boolean emailLoginEnabled;

    private Boolean registrationEmailVerificationEnabled;

    public boolean hasSmtpChanges() {
        return host != null || port != null || username != null || password != null || clearPassword != null
                || fromAddress != null || fromName != null || securityMode != null || connectionTimeoutMs != null
                || readTimeoutMs != null || writeTimeoutMs != null;
    }

}