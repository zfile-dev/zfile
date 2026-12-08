package im.zhaojun.zfile.module.mail.model.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * SMTP 连接安全模式。
 */
@Getter
@AllArgsConstructor
public enum MailSecurityMode {

    NONE("NONE"),
    STARTTLS("STARTTLS"),
    SSL_TLS("SSL_TLS");

    @EnumValue
    @JsonValue
    private final String value;

}