package im.zhaojun.zfile.module.user.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.user.model.request.VerifyLoginTwoFactorAuthenticatorRequest;
import im.zhaojun.zfile.module.user.model.result.LoginTwoFactorAuthenticatorResult;
import im.zhaojun.zfile.module.user.model.result.TwoFAStatusResult;
import im.zhaojun.zfile.module.user.service.User2FAService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.web.bind.annotation.*;

/**
 * 用户双因素认证管理接口
 *
 * @author zhaojun
 */
@Slf4j
@Tag(name = "双因素认证管理接口")
@ApiSort(8)
@RestController
@RequestMapping("/user/2fa")
@SaCheckLogin
public class UserTwoFAController {

    @Resource
    private User2FAService user2FAService;

    @Resource
    private SystemConfigService systemConfigService;

    @ApiOperationSupport(order = 1)
    @Operation(summary = "生成 2FA 配置", description = "生成 2FA 二维码和密钥")
    @GetMapping("/setup")
    @DemoDisable
    public AjaxJson<LoginTwoFactorAuthenticatorResult> setupDevice() {
        Integer userId = ZFileAuthUtil.getCurrentUserId();
        LoginTwoFactorAuthenticatorResult result = user2FAService.setupDevice(userId);
        return AjaxJson.getSuccessData(result);
    }

    @ApiOperationSupport(order = 2)
    @Operation(summary = "验证并绑定 2FA", description = "验证 2FA 验证码并绑定到当前用户")
    @PostMapping("/verify")
    @DemoDisable
    public AjaxJson<Void> deviceVerify(@Valid @RequestBody VerifyLoginTwoFactorAuthenticatorRequest request) {
        Integer userId = ZFileAuthUtil.getCurrentUserId();
        user2FAService.deviceVerify(userId, request.getSecret(), request.getCode());
        return AjaxJson.getSuccess("2FA 绑定成功");
    }

    @ApiOperationSupport(order = 3)
    @Operation(summary = "获取 2FA 状态", description = "获取当前用户的 2FA 配置和启用状态")
    @GetMapping("/status")
    public AjaxJson<TwoFAStatusResult> status() {
        return AjaxJson.getSuccessData(user2FAService.getStatus(ZFileAuthUtil.getCurrentUserId()));
    }

    @ApiOperationSupport(order = 4)
    @Operation(summary = "切换 2FA 启用状态", description = "暂时禁用或重新启用 2FA（保留密钥）")
    @PostMapping("/toggle")
    @DemoDisable
    public AjaxJson<Void> toggle(@RequestParam boolean enabled) {
        Integer userId = ZFileAuthUtil.getCurrentUserId();
        user2FAService.toggleEnabled(userId, enabled);
        return AjaxJson.getSuccess(enabled ? "2FA 已启用" : "2FA 已暂时禁用");
    }

    @ApiOperationSupport(order = 5)
    @Operation(summary = "删除 2FA 配置", description = "完全删除当前用户的 2FA 配置")
    @PostMapping("/delete")
    @DemoDisable
    public AjaxJson<Void> delete() {
        Integer userId = ZFileAuthUtil.getCurrentUserId();
        user2FAService.disable(userId);
        return AjaxJson.getSuccess("2FA 配置已删除");
    }

    @ApiOperationSupport(order = 6)
    @Operation(summary = "检查系统是否启用 2FA 功能")
    @GetMapping("/system-enabled")
    public AjaxJson<Boolean> systemEnabled() {
        SystemConfigDTO systemConfig = systemConfigService.getSystemConfig();
        return AjaxJson.getSuccessData(BooleanUtils.isTrue(systemConfig.getTwoFactorEnable()));
    }

}