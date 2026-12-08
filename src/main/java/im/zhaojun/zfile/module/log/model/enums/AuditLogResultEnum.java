package im.zhaojun.zfile.module.log.model.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 审计日志结果.
 *
 * @author zhaojun
 */
@Getter
@AllArgsConstructor
public enum AuditLogResultEnum {

    SUCCESS("success", "成功"),
    FAIL("fail", "失败");

    @EnumValue
    @JsonValue
    private final String value;

    private final String description;

}