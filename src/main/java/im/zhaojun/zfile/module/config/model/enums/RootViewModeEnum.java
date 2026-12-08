package im.zhaojun.zfile.module.config.model.enums;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 首页视图模式枚举。
 *
 * @author zhaojun
 */
@Getter
@AllArgsConstructor
public enum RootViewModeEnum {

    /**
     * 展示全部存储源。
     */
    ALL("all"),

    /**
     * 自动打开首个存储源。
     */
    FIRST("first"),

    /**
     * 仅有一个可用存储源时自动打开，否则展示全部存储源。
     */
    MIXED("mixed");

    @EnumValue
    @JsonValue
    private final String value;

    /**
     * 根据配置值解析首页视图模式。
     *
     * @param   value
     *          配置值
     * @return  首页视图模式
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static RootViewModeEnum fromValue(String value) {
        if (StrUtil.isBlank(value)) {
            return null;
        }
        for (RootViewModeEnum item : values()) {
            if (StrUtil.equalsIgnoreCase(item.getValue(), value)
                    || StrUtil.equalsIgnoreCase(item.name(), value)) {
                return item;
            }
        }
        throw new IllegalArgumentException("未知首页视图模式: " + value);
    }

}