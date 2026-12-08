package im.zhaojun.zfile.module.config.model.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 文件操作菜单模式枚举，用于控制是否启用右键/长按菜单与悬浮操作条。
 *
 * @author zhaojun
 */
@Getter
@AllArgsConstructor
public enum FileActionModeEnum {

    /**
     * 仅右键/长按菜单
     */
    CONTEXT("context"),

    /**
     * 仅悬浮操作条
     */
    TOOLBAR("toolbar"),

    /**
     * 两者都启用
     */
    BOTH("both");

    @EnumValue
    @JsonValue
    private final String value;

}