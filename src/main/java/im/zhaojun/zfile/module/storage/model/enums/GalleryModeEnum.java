package im.zhaojun.zfile.module.storage.model.enums;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 画廊自动切换模式。
 *
 * @author zhaojun
 */
@Getter
@AllArgsConstructor
public enum GalleryModeEnum {

    /**
     * 不自动进入画廊。
     */
    OFF("OFF"),

    /**
     * 存储源内始终自动进入画廊。
     */
    STORAGE("STORAGE"),

    /**
     * 当前目录图片比例达到阈值时自动进入画廊。
     */
    DIRECTORY_RATIO("DIRECTORY_RATIO");

    @EnumValue
    @JsonValue
    private final String value;


    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static GalleryModeEnum fromValue(String value) {
        if (StrUtil.isBlank(value)) {
            return null;
        }

        for (GalleryModeEnum item : values()) {
            if (StrUtil.equalsIgnoreCase(item.getValue(), value)
                    || StrUtil.equalsIgnoreCase(item.name(), value)) {
                return item;
            }
        }

        if (StrUtil.equalsIgnoreCase("STORAGE_DEFAULT", value)) {
            return STORAGE;
        }
        if (StrUtil.equalsIgnoreCase("DIRECTORYRATIO", value)) {
            return DIRECTORY_RATIO;
        }

        throw new IllegalArgumentException("未知画廊自动切换模式: " + value);
    }

}