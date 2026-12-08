package im.zhaojun.zfile.module.user.model.enums;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 登录图片验证码模式枚举。
 */
@Getter
@AllArgsConstructor
public enum LoginCaptchaModeEnum {

    /**
     * 关闭。
     */
    OFF("off"),

    /**
     * 始终启用。
     */
    ALWAYS("always"),

    /**
     * 失败 N 次后启用。
     */
    AFTER_FAILURES("afterFailures");

    @EnumValue
    @JsonValue
    private final String value;

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static LoginCaptchaModeEnum fromValue(String value) {
        if (StrUtil.isBlank(value)) {
            return null;
        }
        for (LoginCaptchaModeEnum item : values()) {
            if (StrUtil.equalsIgnoreCase(item.getValue(), value)
                    || StrUtil.equalsIgnoreCase(item.name(), value)) {
                return item;
            }
        }
        throw new IllegalArgumentException("未知登录验证码模式: " + value);
    }

}