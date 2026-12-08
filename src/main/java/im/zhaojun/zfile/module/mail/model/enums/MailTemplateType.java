package im.zhaojun.zfile.module.mail.model.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 邮件模板类型。
 */
@Getter
@AllArgsConstructor
public enum MailTemplateType {

    REGISTER_CODE("REGISTER_CODE", "{{code}}"),
    EMAIL_BIND_CODE("EMAIL_BIND_CODE", "{{code}}"),
    PASSWORD_RESET_CODE("PASSWORD_RESET_CODE", "{{code}}"),
    LOGIN_CODE("LOGIN_CODE", "{{code}}");

    @EnumValue
    @JsonValue
    private final String value;

    private final String requiredVariable;

}