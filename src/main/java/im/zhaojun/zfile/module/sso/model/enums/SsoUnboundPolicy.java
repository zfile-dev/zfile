package im.zhaojun.zfile.module.sso.model.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 未绑定外部身份的处理策略。
 */
@Getter
@AllArgsConstructor
public enum SsoUnboundPolicy {

    BIND_ONLY("BIND_ONLY"),
    JIT_CREATE("JIT_CREATE"),
    REJECT("REJECT");

    @EnumValue
    @JsonValue
    private final String value;

}