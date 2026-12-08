package im.zhaojun.zfile.module.dns.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import cn.hutool.core.util.StrUtil;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * DNS 模式枚举。
 */
@Getter
@AllArgsConstructor
public enum DnsModeEnum {

    /**
     * 使用系统 DNS。
     */
    SYSTEM("system"),

    /**
     * 使用自定义 DNS。
     */
    CUSTOM("custom");

    @EnumValue
    @JsonValue
    private final String value;

    /**
     * 根据值解析枚举。
     *
     * @param   value
     *          枚举值
     *
     * @return  枚举
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static DnsModeEnum fromValue(String value) {
        if (StrUtil.isBlank(value)) {
            return null;
        }
        for (DnsModeEnum dnsModeEnum : values()) {
            if (StrUtil.equalsIgnoreCase(dnsModeEnum.getValue(), value)
                    || StrUtil.equalsIgnoreCase(dnsModeEnum.name(), value)) {
                return dnsModeEnum;
            }
        }
        throw new IllegalArgumentException("未知 DNS 模式: " + value);
    }

}