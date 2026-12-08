package im.zhaojun.zfile.module.password.model.enums;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 密码文件夹匹配模式枚举。
 *
 * @author zhaojun
 */
@Getter
@AllArgsConstructor
public enum PasswordMatchModeEnum {

    /**
     * 仅根目录。
     */
    ROOT_ONLY("ROOT_ONLY"),

    /**
     * 仅指定文件夹。
     */
    FOLDER_ONLY("FOLDER_ONLY"),

    /**
     * 指定文件夹及一级子级。
     */
    FOLDER_AND_CHILDREN("FOLDER_AND_CHILDREN"),

    /**
     * 指定文件夹及所有子级。
     */
    FOLDER_AND_DESCENDANTS("FOLDER_AND_DESCENDANTS"),

    /**
     * 文件夹名称包含关键字。
     */
    FOLDER_NAME_CONTAINS("FOLDER_NAME_CONTAINS"),

    /**
     * 自定义 Glob 表达式。
     */
    CUSTOM_GLOB("CUSTOM_GLOB");

    @EnumValue
    @JsonValue
    private final String value;

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static PasswordMatchModeEnum fromValue(String value) {
        if (StrUtil.isBlank(value)) {
            return null;
        }
        for (PasswordMatchModeEnum item : values()) {
            if (StrUtil.equalsIgnoreCase(item.getValue(), value)
                    || StrUtil.equalsIgnoreCase(item.name(), value)) {
                return item;
            }
        }
        throw new IllegalArgumentException("未知密码文件夹匹配模式: " + value);
    }

}