package im.zhaojun.zfile.module.storage.model.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 存储源参数类型枚举
 *
 * @author zhaojun
 */
@Getter
@AllArgsConstructor
public enum StorageParamTypeEnum {

    /**
     * 输入框
     */
    INPUT("input"),

    /**
     * 数字输入框
     */
    NUMBER("number"),

    /**
     * 多行文本输入框
     */
    TEXTAREA("textarea"),

    /**
     * 下拉框
     */
    SELECT("select"),

    /**
     * 开关
     */
    SWITCH("switch"),

    /**
     * 密码输入框
     */
    PASSWORD("password");

    @EnumValue
    @JsonValue
    private final String value;

}