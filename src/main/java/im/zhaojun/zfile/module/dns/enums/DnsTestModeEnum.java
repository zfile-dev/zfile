package im.zhaojun.zfile.module.dns.enums;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * DNS 测试模式枚举。
 */
@Getter
@AllArgsConstructor
public enum DnsTestModeEnum {

    /**
     * 仅测试系统 DNS。
     */
    SYSTEM("system"),

    /**
     * 仅测试自定义 DNS。
     */
    CUSTOM("custom"),

    /**
     * 同时测试系统 DNS 与自定义 DNS。
     */
    BOTH("both");

    @EnumValue
    @JsonValue
    private final String value;

    /**
     * 根据值解析枚举。
     *
     * @param value 枚举值
     *
     * @return 枚举
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static DnsTestModeEnum fromValue(String value) {
        if (StrUtil.isBlank(value)) {
            return null;
        }
        for (DnsTestModeEnum dnsTestModeEnum : values()) {
            if (StrUtil.equalsIgnoreCase(dnsTestModeEnum.getValue(), value)
                    || StrUtil.equalsIgnoreCase(dnsTestModeEnum.name(), value)) {
                return dnsTestModeEnum;
            }
        }
        throw new IllegalArgumentException("未知 DNS 测试模式: " + value);
    }

}