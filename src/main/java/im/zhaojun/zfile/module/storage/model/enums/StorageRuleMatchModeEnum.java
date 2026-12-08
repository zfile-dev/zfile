package im.zhaojun.zfile.module.storage.model.enums;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 存储源规则匹配模式枚举。
 *
 * @author zhaojun
 */
@Getter
@AllArgsConstructor
public enum StorageRuleMatchModeEnum {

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
     * 文件夹或文件名称包含关键字。
     */
    FOLDER_NAME_CONTAINS("FOLDER_NAME_CONTAINS"),

    /**
     * 文件扩展名。
     */
    FILE_EXTENSION("FILE_EXTENSION"),

    /**
     * 自定义 Glob 表达式。
     */
    CUSTOM_GLOB("CUSTOM_GLOB");

    @EnumValue
    @JsonValue
    private final String value;


    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static StorageRuleMatchModeEnum fromValue(String value) {
        if (StrUtil.isBlank(value)) {
            return null;
        }

        for (StorageRuleMatchModeEnum item : values()) {
            if (StrUtil.equalsIgnoreCase(item.getValue(), value)
                    || StrUtil.equalsIgnoreCase(item.name(), value)) {
                return item;
            }
        }

        throw new IllegalArgumentException("未知存储源规则匹配模式: " + value);
    }

}