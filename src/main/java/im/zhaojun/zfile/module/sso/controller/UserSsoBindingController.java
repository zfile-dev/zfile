package im.zhaojun.zfile.module.sso.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import im.zhaojun.zfile.core.annotation.ApiLimit;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.sso.model.response.UserSsoBindingResponse;
import im.zhaojun.zfile.module.sso.service.SsoService;
import im.zhaojun.zfile.module.sso.service.UserSsoBindingService;
import im.zhaojun.zfile.module.user.model.request.PasskeyLoginRequest;
import im.zhaojun.zfile.module.user.model.request.UserLoginRequest;
import im.zhaojun.zfile.module.user.model.result.PasskeyAssertionOptionsResult;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 当前用户 SSO 外部账号绑定管理接口。
 */
@Tag(name = "用户 SSO 账号绑定")
@RestController
@RequestMapping("/user/sso")
@SaCheckLogin
@RequiredArgsConstructor
public class UserSsoBindingController {

    private final SsoService ssoService;

    private final UserSsoBindingService userSsoBindingService;

    /**
     * 查询当前用户外部账号绑定。
     *
     * @return  绑定列表
     */
    @GetMapping("/bindings")
    @Operation(summary = "查询当前用户 SSO 绑定")
    public AjaxJson<List<UserSsoBindingResponse>> list() {
        return AjaxJson.getSuccessData(userSsoBindingService.listByUserId(ZFileAuthUtil.getCurrentUserId()));
    }

    /**
     * 创建当前用户安全验证所需的 Passkey 认证选项。
     *
     * @return  Passkey 认证选项
     */
    @GetMapping("/passkey/start")
    @Operation(summary = "开始使用 Passkey 进行 SSO 安全验证")
    @ApiLimit(timeout = 60, maxCount = 10)
    public AjaxJson<PasskeyAssertionOptionsResult> startPasskeyStepUp() {
        return AjaxJson.getSuccessData(
                ssoService.startPasskeyStepUp(ZFileAuthUtil.getCurrentUserId()));
    }

    /**
     * 完成安全验证并发起外部账号绑定。
     *
     * @param   provider
     *          服务商标识
     * @param   request
     *          本地账号安全验证信息
     * @return  服务商授权地址
     */
    @PostMapping("/bind/{provider}/start")
    @Operation(summary = "完成安全验证并开始绑定 SSO 账号")
    @DemoDisable
    public AjaxJson<String> startBinding(@PathVariable String provider,
                                         @Valid @RequestBody UserLoginRequest request) {
        return AjaxJson.getSuccessData(
                ssoService.startBinding(provider, ZFileAuthUtil.getCurrentUserId(), request));
    }

    /**
     * 使用 Passkey 验证当前用户并发起外部账号绑定。
     *
     * @param   provider
     *          服务商标识
     * @param   request
     *          Passkey 认证信息
     * @return  服务商授权地址
     */
    @PostMapping("/bind/{provider}/passkey")
    @Operation(summary = "使用 Passkey 验证并开始绑定 SSO 账号")
    @ApiLimit(timeout = 60, maxCount = 10)
    @DemoDisable
    public AjaxJson<String> startBindingWithPasskey(@PathVariable String provider,
                                                    @Valid @RequestBody PasskeyLoginRequest request) {
        return AjaxJson.getSuccessData(ssoService.startBindingWithPasskey(
                provider, ZFileAuthUtil.getCurrentUserId(), request));
    }

    /**
     * 完成安全验证并解绑外部账号。
     *
     * @param   bindingId
     *          绑定 ID
     * @param   request
     *          本地账号安全验证信息
     * @return  操作结果
     */
    @DeleteMapping("/bindings/{bindingId}")
    @Operation(summary = "完成安全验证并解绑 SSO 账号")
    @DemoDisable
    public AjaxJson<Void> unbind(@PathVariable Integer bindingId,
                                 @Valid @RequestBody UserLoginRequest request) {
        ssoService.unbind(ZFileAuthUtil.getCurrentUserId(), bindingId, request);
        return AjaxJson.getSuccess("外部账号已解绑");
    }

    /**
     * 使用 Passkey 验证当前用户并解绑外部账号。
     *
     * @param   bindingId
     *          绑定 ID
     * @param   request
     *          Passkey 认证信息
     * @return  操作结果
     */
    @DeleteMapping("/bindings/{bindingId}/passkey")
    @Operation(summary = "使用 Passkey 验证并解绑 SSO 账号")
    @ApiLimit(timeout = 60, maxCount = 10)
    @DemoDisable
    public AjaxJson<Void> unbindWithPasskey(@PathVariable Integer bindingId,
                                            @Valid @RequestBody PasskeyLoginRequest request) {
        ssoService.unbindWithPasskey(ZFileAuthUtil.getCurrentUserId(), bindingId, request);
        return AjaxJson.getSuccess("外部账号已解绑");
    }

}