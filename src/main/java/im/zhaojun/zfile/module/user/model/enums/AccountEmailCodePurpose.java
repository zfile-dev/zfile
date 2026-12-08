package im.zhaojun.zfile.module.user.model.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum AccountEmailCodePurpose {

    BIND_EMAIL("BIND_EMAIL"),
    RESET_PASSWORD("RESET_PASSWORD"),
    LOGIN("LOGIN");

    @EnumValue
    private final String value;

}