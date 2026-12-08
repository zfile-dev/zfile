package im.zhaojun.zfile.module.mail.model.result;

import im.zhaojun.zfile.module.mail.model.enums.MailSecurityMode;
import lombok.Data;

@Data
public class MailConfigResult {

    private String host;

    private Integer port;

    private String username;

    private Boolean passwordConfigured;

    private String fromAddress;

    private String fromName;

    private MailSecurityMode securityMode;

    private Integer connectionTimeoutMs;

    private Integer readTimeoutMs;

    private Integer writeTimeoutMs;

    private Boolean configured;

    private Boolean passwordResetEnabled;

    private Boolean emailLoginEnabled;

    private Boolean registrationEnabled;

    private Boolean registrationEmailVerificationEnabled;

}