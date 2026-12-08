package im.zhaojun.zfile.module.config.model.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum HeaderLayoutEnum {

    DUAL("dual"),
    SINGLE("single");

    @EnumValue
    @JsonValue
    private final String value;

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static HeaderLayoutEnum fromValue(String value) {
        for (HeaderLayoutEnum layout : values()) {
            if (layout.value.equals(value)) {
                return layout;
            }
        }
        throw new IllegalArgumentException("未知前台页头布局: " + value);
    }

}