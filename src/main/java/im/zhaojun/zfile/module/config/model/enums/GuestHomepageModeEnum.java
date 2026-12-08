package im.zhaojun.zfile.module.config.model.enums;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 访客首页显示模式枚举。
 */
@Getter
@AllArgsConstructor
public enum GuestHomepageModeEnum {

    /**
     * 默认首页。
     */
    DEFAULT("default"),

    /**
     * 跳转到登录页。
     */
    REDIRECT_LOGIN("redirectLogin"),

    /**
     * 显示自定义文本。
     */
    CUSTOM_TEXT("customText"),

    /**
     * 高级自定义 HTML。
     */
    CUSTOM_HTML("customHtml");

    @EnumValue
    @JsonValue
    private final String value;

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static GuestHomepageModeEnum fromValue(String value) {
        if (StrUtil.isBlank(value)) {
            return null;
        }
        for (GuestHomepageModeEnum item : values()) {
            if (StrUtil.equalsIgnoreCase(item.getValue(), value)
                    || StrUtil.equalsIgnoreCase(item.name(), value)) {
                return item;
            }
        }
        throw new IllegalArgumentException("未知访客首页模式: " + value);
    }

}