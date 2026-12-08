package im.zhaojun.zfile.module.log.model.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 审计日志类型.
 *
 * @author zhaojun
 */
@Getter
@AllArgsConstructor
public enum AuditLogTypeEnum {

    LOGIN("login", "登录"),
    USER("user", "用户"),
    SECURITY("security", "安全"),
    CONFIG("config", "配置"),
    STORAGE("storage", "存储源"),
    FILE("file", "文件"),
    SHARE("share", "分享"),
    LINK("link", "直/短链"),
    RULE("rule", "规则"),
    LOG_MANAGEMENT("logManagement", "日志管理");

    @EnumValue
    @JsonValue
    private final String value;

    private final String description;

}