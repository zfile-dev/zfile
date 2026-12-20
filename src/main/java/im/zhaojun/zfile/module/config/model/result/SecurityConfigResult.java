package im.zhaojun.zfile.module.config.model.result;

import im.zhaojun.zfile.module.user.model.enums.LoginCaptchaModeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "登录与认证设置响应参数类")
public class SecurityConfigResult {

    private Boolean passwordLoginEnable;

    @Schema(title = "是否在首页显示登录入口", example = "true")
    private Boolean showLogin;

    @Schema(title = "专用登录路径", example = "admin")
    private String secureLoginEntry;

    @Schema(title = "登录图片验证码模式", example = "afterFailures")
    private LoginCaptchaModeEnum loginCaptchaMode;

    @Schema(title = "登录图片验证码失败次数阈值", example = "3")
    private Integer loginCaptchaFailThreshold;

    @Schema(title = "登录图片验证码重置窗口（分钟）", example = "10")
    private Integer loginCaptchaResetWindowMinutes;

    @Schema(title = "是否启用 IP 登录锁定", example = "false")
    private Boolean loginIpLockEnabled;

    @Schema(title = "IP 登录失败次数阈值", example = "5")
    private Integer loginIpFailThreshold;

    @Schema(title = "IP 登录失败统计窗口（分钟）", example = "10")
    private Integer loginIpFailWindowMinutes;

    @Schema(title = "IP 登录锁定时长（分钟）", example = "15")
    private Integer loginIpLockMinutes;

    @Schema(title = "是否启用登录 Turnstile 校验", example = "false")
    private Boolean loginTurnstileEnable;

    @Schema(title = "登录 Turnstile Site Key")
    private String loginTurnstileSiteKey;

    @Schema(title = "是否已配置登录 Turnstile Secret Key", example = "true")
    private Boolean loginTurnstileSecretConfigured;

    @Schema(title = "是否启用 Passkey 登录", example = "true")
    private Boolean passkeyEnable;

    @Schema(title = "登录页是否自动启用 Passkey", example = "false")
    private Boolean passkeyAutoLogin;

    @Schema(title = "是否启用双因素认证功能", example = "true")
    private Boolean twoFactorEnable;

    @Schema(title = "密码最低强度", example = "3")
    private Integer passwordMinStrength;

    @Schema(title = "密码过期天数", example = "0")
    private Integer passwordExpireDays;

    @Schema(title = "密码历史不可重复次数", example = "3")
    private Integer passwordHistoryCount;

    @Schema(title = "密码最少位数", example = "8")
    private Integer passwordMinLength;

    @Schema(title = "修改密码后注销其他会话", example = "true")
    private Boolean passwordChangeLogoutSessions;

}