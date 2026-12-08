package im.zhaojun.zfile.module.storage.model.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;

/**
 * 上传冲突处理策略.
 *
 * @author zhaojun
 */
@Getter
public enum UploadConflictStrategyEnum {

    /**
     * 覆盖(默认; 请求未指定策略时使用).
     */
    OVERWRITE("overwrite"),

    /**
     * 跳过, 不写入.
     */
    SKIP("skip"),

    /**
     * 以新名上传(如 file(1).txt), 仅需上传权限.
     */
    RENAME("rename"),

    /**
     * 目标已存在则报错, 用于预检无冲突项, 杜绝迟到冲突被静默覆盖.
     */
    FAIL_ON_EXIST("failOnExist");

    @JsonValue
    @EnumValue
    private final String value;

    UploadConflictStrategyEnum(String value) {
        this.value = value;
    }

    /**
     * 解析上传冲突策略, 兼容前端 lowerCamel 值与后端枚举名, 空值回退为 {@link #OVERWRITE}.
     *
     * @param   value
     *          策略值
     * @return  上传冲突策略
     */
    @JsonCreator
    public static UploadConflictStrategyEnum from(String value) {
        if (value == null || value.isBlank()) {
            return OVERWRITE;
        }
        String normalized = value.trim();
        for (UploadConflictStrategyEnum strategy : values()) {
            if (strategy.name().equalsIgnoreCase(normalized) || strategy.value.equalsIgnoreCase(normalized)) {
                return strategy;
            }
        }
        throw new IllegalArgumentException("不支持的上传冲突策略: " + value);
    }

    /**
     * 是否要求"目标不存在才写入", 即非覆盖语义, 用于直传型条件写入开关.
     *
     * @return  非 OVERWRITE 时为 true
     */
    public boolean requiresConditionalCreate() {
        return this != OVERWRITE;
    }

}