package im.zhaojun.zfile.module.config.model.request;

import im.zhaojun.zfile.module.user.model.enums.LoginCaptchaModeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "登录与认证设置请求参数类")
public class UpdateSecuritySettingRequest {

    private Boolean passwordLoginEnable;

    @Schema(title = "是否在首页显示登录入口", example = "true")
    private Boolean showLogin;

    @Schema(title = "专用登录路径", description = "仅允许字母、数字、短横线和下划线，长度不超过 32", example = "admin")
    @Size(max = 32, message = "安全登录入口长度不能超过 32 个字符")
    @Pattern(regexp = "^[A-Za-z0-9_-]*$", message = "安全登录入口只能包含字母、数字、短横线和下划线")
    private String secureLoginEntry;

    @Schema(title = "是否启用登录 Turnstile 校验", example = "false")
    private Boolean loginTurnstileEnable;

    @Schema(title = "登录 Turnstile Site Key")
    @Size(max = 255)
    private String loginTurnstileSiteKey;

    @Schema(title = "登录 Turnstile Secret Key")
    @Size(max = 255)
    private String loginTurnstileSecretKey;

    @Schema(title = "是否清空登录 Turnstile Secret Key", example = "false")
    private Boolean clearLoginTurnstileSecretKey;

    @Schema(title = "登录 Turnstile 配置验证 Token")
    @Size(max = 2048, message = "Turnstile Token 长度不能超过 2048 个字符")
    private String loginTurnstileToken;

    @Schema(title = "是否启用 Passkey 登录", example = "true")
    private Boolean passkeyEnable;

    @Schema(title = "登录页是否自动启用 Passkey", description = "仅对支持 Conditional UI 的浏览器生效", example = "false")
    private Boolean passkeyAutoLogin;

    @Schema(title = "是否启用双因素认证功能", example = "true")
    private Boolean twoFactorEnable;

    @Schema(title = "登录图片验证码模式", example = "afterFailures")
    private LoginCaptchaModeEnum loginCaptchaMode;

    @Schema(title = "登录图片验证码失败次数阈值", example = "3")
    @Min(value = 1, message = "登录图片验证码失败次数阈值不能小于 1")
    @Max(value = 99, message = "登录图片验证码失败次数阈值不能大于 99")
    private Integer loginCaptchaFailThreshold;

    @Schema(title = "登录图片验证码重置窗口（分钟）", example = "10")
    @Min(value = 1, message = "登录图片验证码重置窗口不能小于 1 分钟")
    @Max(value = 1440, message = "登录图片验证码重置窗口不能大于 1440 分钟")
    private Integer loginCaptchaResetWindowMinutes;

    @Schema(title = "是否启用 IP 登录锁定", example = "false")
    private Boolean loginIpLockEnabled;

    @Schema(title = "IP 登录失败次数阈值", example = "5")
    @Min(value = 1, message = "IP 登录失败次数阈值不能小于 1")
    @Max(value = 999, message = "IP 登录失败次数阈值不能大于 999")
    private Integer loginIpFailThreshold;

    @Schema(title = "IP 登录失败统计窗口（分钟）", example = "10")
    @Min(value = 1, message = "IP 登录失败统计窗口不能小于 1 分钟")
    @Max(value = 1440, message = "IP 登录失败统计窗口不能大于 1440 分钟")
    private Integer loginIpFailWindowMinutes;

    @Schema(title = "IP 登录锁定时长（分钟）", example = "15")
    @Min(value = 1, message = "IP 登录锁定时长不能小于 1 分钟")
    @Max(value = 10080, message = "IP 登录锁定时长不能大于 10080 分钟")
    private Integer loginIpLockMinutes;

    @Schema(title = "密码最低强度", description = "1=较弱,2=中等,3=较强", example = "3")
    @Min(value = 1, message = "密码最低强度不能小于 1")
    @Max(value = 3, message = "密码最低强度不能大于 3")
    private Integer passwordMinStrength;

    @Schema(title = "密码过期天数", description = "0 表示不限制", example = "0")
    @Min(value = 0, message = "密码过期天数不能小于 0")
    @Max(value = 3650, message = "密码过期天数不能大于 3650")
    private Integer passwordExpireDays;

    @Schema(title = "密码历史不可重复次数", description = "0 表示不校验", example = "3")
    @Min(value = 0, message = "密码历史不可重复次数不能小于 0")
    @Max(value = 24, message = "密码历史不可重复次数不能大于 24")
    private Integer passwordHistoryCount;

    @Schema(title = "密码最少位数", description = "默认 8", example = "8")
    @Min(value = 4, message = "密码最少位数不能小于 4")
    @Max(value = 128, message = "密码最少位数不能大于 128")
    private Integer passwordMinLength;

    @Schema(title = "修改密码后注销其他会话", example = "true")
    private Boolean passwordChangeLogoutSessions;

}