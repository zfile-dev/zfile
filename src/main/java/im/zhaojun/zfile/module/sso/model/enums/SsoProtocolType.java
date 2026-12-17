package im.zhaojun.zfile.module.sso.model.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * SSO 认证协议类型。
 */
@Getter
@AllArgsConstructor
public enum SsoProtocolType {

    OIDC("OIDC"),
    OAUTH2("OAUTH2"),
    WEWORK("WEWORK"),
    DINGTALK("DINGTALK");

    @EnumValue
    @JsonValue
    private final String value;

}