package im.zhaojun.zfile.module.config.model.enums;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 访客首页策略作用范围枚举。
 */
@Getter
@AllArgsConstructor
public enum GuestHomepageScopeEnum {

    /**
     * 仅文件首页生效。
     */
    FILE_HOME("fileHome"),

    /**
     * 仅分享页面生效。
     */
    SHARE("share"),

    /**
     * 文件首页和分享页面都生效。
     */
    ALL("all");

    @EnumValue
    @JsonValue
    private final String value;

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static GuestHomepageScopeEnum fromValue(String value) {
        if (StrUtil.isBlank(value)) {
            return null;
        }
        for (GuestHomepageScopeEnum item : values()) {
            if (StrUtil.equalsIgnoreCase(item.getValue(), value)
                    || StrUtil.equalsIgnoreCase(item.name(), value)) {
                return item;
            }
        }
        throw new IllegalArgumentException("未知访客首页策略作用范围: " + value);
    }

}