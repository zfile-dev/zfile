package im.zhaojun.zfile.module.sso.controller;

import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.module.sso.model.request.SsoBindingConfirmRequest;
import im.zhaojun.zfile.module.sso.model.request.SsoPasskeyBindingConfirmRequest;
import im.zhaojun.zfile.module.sso.model.request.SsoPasskeyBindingStartRequest;
import im.zhaojun.zfile.module.sso.model.request.SsoSecondFactorRequest;
import im.zhaojun.zfile.module.sso.model.response.SsoExchangeResponse;
import im.zhaojun.zfile.module.sso.service.SsoLoginFlowService;
import im.zhaojun.zfile.module.sso.service.SsoService;
import im.zhaojun.zfile.module.user.model.result.PasskeyAssertionOptionsResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.view.RedirectView;

/**
 * 单点登录接口
 *
 * @author OnEvent
 */
@Slf4j
@Tag(name = "单点登录")
@RestController
@RequestMapping("/sso")
@RequiredArgsConstructor
class SsoController {

    private final SsoService ssoService;

    private final SsoLoginFlowService ssoLoginFlowService;

    /**
     * 发起 SSO 登录授权。
     *
     * @param   provider
     *          服务商标识
     * @return  服务商授权页重定向
     */
    @GetMapping("/{provider}/login")
    @Operation(summary = "获取单点登录地址")
    public RedirectView login(@PathVariable String provider) {
        String url = ssoService.startLogin(provider);

        RedirectView redirect = new RedirectView();
        redirect.setUrl(url);
        redirect.setStatusCode(HttpStatus.SEE_OTHER);
        return redirect;
    }

    /**
     * 处理 SSO 授权回调。
     *
     * @param   provider
     *          服务商标识
     * @param   code
     *          授权码
     * @param   authCode
     *          兼容 auth_code 参数
     * @param   dingTalkCode
     *          钉钉回调授权码
     * @param   state
     *          授权事务 state
     * @return  前端中转页重定向
     */
    @GetMapping("/{provider}/login/callback")
    @Operation(summary = "单点登录回调接口")
    public RedirectView callback(@PathVariable("provider") String provider,
                                 @RequestParam(value = "code", required = false) String code,
                                 @RequestParam(value = "auth_code", required = false) String authCode,
                                 @RequestParam(value = "authCode", required = false) String dingTalkCode,
                                 @RequestParam("state") String state) {
        if (code == null) {
            code = authCode != null ? authCode : dingTalkCode;
        }
        String url = ssoService.callbackHandler(provider, code, state);

        RedirectView redirect = new RedirectView();
        redirect.setUrl(url);
        redirect.setStatusCode(HttpStatus.SEE_OTHER);
        return redirect;
    }

    /**
     * 兑换 SSO 回调中转码。
     *
     * @param   code
     *          一次性中转码
     * @return  下一步动作
     */
    @PostMapping("/login/exchange")
    @Operation(summary = "兑换 SSO 一次性登录码")
    public AjaxJson<SsoExchangeResponse> exchangeLoginCode(@RequestParam("code") String code) {
        return AjaxJson.getSuccessData(ssoLoginFlowService.exchange(code));
    }

    /**
     * 认证本地账号并确认外部身份绑定。
     *
     * @param   request
     *          绑定确认请求
     * @return  登录结果动作
     */
    @PostMapping("/binding/confirm")
    @DemoDisable
    @Operation(summary = "认证本地账号并确认 SSO 绑定")
    public AjaxJson<SsoExchangeResponse> confirmBinding(@Valid @RequestBody SsoBindingConfirmRequest request) {
        return AjaxJson.getSuccessData(ssoLoginFlowService.confirmBinding(request));
    }

    /**
     * 创建首次 SSO 登录绑定已有账号所需的 Passkey 认证选项。
     *
     * @param   request
     *          待绑定凭证
     * @return  Passkey 认证选项
     */
    @PostMapping("/binding/passkey/start")
    @DemoDisable
    @Operation(summary = "开始使用 Passkey 确认 SSO 绑定")
    public AjaxJson<PasskeyAssertionOptionsResult> startPasskeyBinding(
            @Valid @RequestBody SsoPasskeyBindingStartRequest request) {
        return AjaxJson.getSuccessData(ssoLoginFlowService.startPasskeyBinding(request.getBindingToken()));
    }

    /**
     * 使用 Passkey 认证本地账号并确认外部身份绑定。
     *
     * @param   request
     *          Passkey 绑定确认请求
     * @return  登录结果动作
     */
    @PostMapping("/binding/passkey/confirm")
    @DemoDisable
    @Operation(summary = "使用 Passkey 认证本地账号并确认 SSO 绑定")
    public AjaxJson<SsoExchangeResponse> confirmPasskeyBinding(
            @Valid @RequestBody SsoPasskeyBindingConfirmRequest request) {
        return AjaxJson.getSuccessData(ssoLoginFlowService.confirmPasskeyBinding(request));
    }

    /**
     * 完成 SSO 登录本地双因素认证。
     *
     * @param   request
     *          双因素认证请求
     * @return  登录结果动作
     */
    @PostMapping("/login/second-factor")
    @Operation(summary = "完成 SSO 登录双因素认证")
    public AjaxJson<SsoExchangeResponse> verifySecondFactor(@Valid @RequestBody SsoSecondFactorRequest request) {
        return AjaxJson.getSuccessData(ssoLoginFlowService.verifySecondFactor(request));
    }

}