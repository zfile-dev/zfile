package im.zhaojun.zfile.module.user.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import im.zhaojun.zfile.core.annotation.ApiLimit;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.ClientIpUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.request.BindEmailRequest;
import im.zhaojun.zfile.module.user.model.request.SendAccountEmailCodeRequest;
import im.zhaojun.zfile.module.user.model.result.UserEmailResult;
import im.zhaojun.zfile.module.user.service.AccountEmailService;
import im.zhaojun.zfile.module.user.service.UserQueryService;
import im.zhaojun.zfile.module.user.service.login.PasswordTransferCryptoService;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "用户邮箱管理")
@RestController
@RequestMapping("/user/email")
@SaCheckLogin
public class UserEmailController {

    @Resource
    private UserQueryService userQueryService;

    @Resource
    private AccountEmailService accountEmailService;

    @Resource
    private PasswordTransferCryptoService passwordTransferCryptoService;

    /**
     * 获取当前用户邮箱状态。
     *
     * @return  当前用户邮箱状态
     */
    @GetMapping
    @Operation(summary = "获取当前用户邮箱状态")
    public AjaxJson<UserEmailResult> getEmail() {
        User user = userQueryService.getById(ZFileAuthUtil.getCurrentUserId());
        if (user == null) {
            throw new BizException(ErrorCode.BIZ_USER_NOT_EXIST);
        }
        return AjaxJson.getSuccessData(new UserEmailResult(user.getEmail(), user.getEmailVerified(),
                user.getPendingEmail(), StringUtils.isNotBlank(user.getPassword())));
    }

    public record UnbindEmailRequest(@NotBlank @Size(max = 320) String email, @Size(max = 512) String currentPassword) {
    }

    @PostMapping("/unbind")
    @SaCheckRole("admin")
    @DemoDisable
    @ApiLimit(timeout = 60, maxCount = 10)
    @Operation(summary = "解绑当前管理员的邮箱")
    public AjaxJson<Void> unbind(@RequestBody @Valid UnbindEmailRequest request) {
        accountEmailService.unbind(ZFileAuthUtil.getCurrentUserId(), request.email(),
                passwordTransferCryptoService.decryptIfEncrypted(request.currentPassword()));
        return AjaxJson.getSuccess("邮箱解绑成功");
    }

    /**
     * 发送绑定邮箱验证码。
     *
     * @param   request
     *          目标邮箱
     * @return  空成功响应
     */
    @PostMapping("/code")
    @DemoDisable
    @ApiLimit(timeout = 60, maxCount = 5)
    @Operation(summary = "发送绑定邮箱验证码")
    public AjaxJson<Void> sendCode(@Valid @RequestBody SendAccountEmailCodeRequest request) {
        accountEmailService.sendBindCode(ZFileAuthUtil.getCurrentUserId(), request.getEmail(),
                ClientIpUtils.getRequiredClientIp());
        return AjaxJson.getSuccess("验证码已发送");
    }

    /**
     * 验证并绑定邮箱。
     *
     * @param   request
     *          邮箱、验证码与当前密码
     * @return  空成功响应
     */
    @PostMapping("/bind")
    @DemoDisable
    @ApiLimit(timeout = 60, maxCount = 10)
    @Operation(summary = "绑定或换绑邮箱")
    public AjaxJson<Void> bind(@Valid @RequestBody BindEmailRequest request) {
        request.setCurrentPassword(passwordTransferCryptoService.decryptIfEncrypted(request.getCurrentPassword()));
        accountEmailService.bind(ZFileAuthUtil.getCurrentUserId(), request.getEmail(),
                request.getCode(), request.getCurrentPassword());
        return AjaxJson.getSuccess("邮箱绑定成功");
    }

}