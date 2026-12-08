package im.zhaojun.zfile.module.user.controller;

import cn.dev33.satoken.stp.StpUtil;
import im.zhaojun.zfile.core.annotation.ApiLimit;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.ClientIpUtils;
import im.zhaojun.zfile.module.user.model.request.ConfirmPasswordResetRequest;
import im.zhaojun.zfile.module.user.model.request.RequestPasswordResetRequest;
import im.zhaojun.zfile.module.user.model.result.PasswordResetConfigResult;
import im.zhaojun.zfile.module.user.service.PasswordResetService;
import im.zhaojun.zfile.module.user.service.login.PasswordTransferCryptoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "邮箱找回密码")
@RestController
@RequestMapping("/user/password-reset")
public class PasswordResetController {

    @Resource
    private PasswordResetService passwordResetService;

    @Resource
    private PasswordTransferCryptoService passwordTransferCryptoService;

    /**
     * 获取找回密码公开配置。
     *
     * @param   entry
     *          安全登录入口
     * @return  找回密码配置
     */
    @GetMapping("/config")
    @Operation(summary = "获取找回密码配置")
    public AjaxJson<PasswordResetConfigResult> getConfig(
            @RequestParam(value = "entry", required = false, defaultValue = "") String entry) {
        return AjaxJson.getSuccessData(passwordResetService.getConfig(entry));
    }

    /**
     * 请求密码重置验证码。
     *
     * @param   request
     *          登录标识与安全入口
     * @return  统一成功响应
     */
    @PostMapping("/code")
    @DemoDisable
    @ApiLimit(timeout = 60, maxCount = 5)
    @Operation(summary = "请求密码重置验证码")
    public AjaxJson<Void> requestCode(@Valid @RequestBody RequestPasswordResetRequest request) {
        passwordResetService.requestCode(request.getIdentifier(), request.getEntry(), ClientIpUtils.getRequiredClientIp());
        return AjaxJson.getSuccess("如果账号存在且已绑定邮箱，验证码将发送到该邮箱");
    }

    /**
     * 使用邮箱验证码重置密码。
     *
     * @param   request
     *          重置密码请求
     * @return  空成功响应
     */
    @PostMapping("/confirm")
    @DemoDisable
    @ApiLimit(timeout = 60, maxCount = 10)
    @Operation(summary = "确认重置密码")
    public AjaxJson<Void> confirm(@Valid @RequestBody ConfirmPasswordResetRequest request) {
        request.setPassword(passwordTransferCryptoService.decryptIfEncrypted(request.getPassword()));
        request.setConfirmPassword(passwordTransferCryptoService.decryptIfEncrypted(request.getConfirmPassword()));
        Integer userId = passwordResetService.reset(request.getIdentifier(), request.getEntry(), request.getCode(),
                request.getPassword(), request.getConfirmPassword());
        StpUtil.logout(userId);
        return AjaxJson.getSuccess("密码重置成功，请重新登录");
    }

}