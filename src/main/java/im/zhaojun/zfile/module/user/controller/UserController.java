package im.zhaojun.zfile.module.user.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.stp.StpUtil;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.annotation.ApiLimit;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.annotation.LoginLogging;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.DateUtils;
import im.zhaojun.zfile.core.util.ClientIpUtils;
import im.zhaojun.zfile.module.user.model.request.EmailLoginRequest;
import im.zhaojun.zfile.module.user.model.request.SendAccountEmailCodeRequest;
import im.zhaojun.zfile.module.user.service.login.EmailLoginService;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.user.util.LoginEntryPathUtils;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.user.constant.LoginType;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.request.PasskeyLoginRequest;
import im.zhaojun.zfile.module.user.model.result.LoginVerifyStateResult;
import im.zhaojun.zfile.module.user.model.request.UpdateUserPwdRequest;
import im.zhaojun.zfile.module.user.model.request.UserLoginRequest;
import im.zhaojun.zfile.module.user.model.result.CheckLoginResult;
import im.zhaojun.zfile.module.user.model.result.LoginResult;
import im.zhaojun.zfile.module.user.model.result.LoginPasswordPublicKeyResult;
import im.zhaojun.zfile.module.user.model.result.LoginVerifyImgResult;
import im.zhaojun.zfile.module.user.model.result.PasskeyAssertionOptionsResult;
import im.zhaojun.zfile.module.user.model.result.PasskeyLoginConfigResult;
import im.zhaojun.zfile.module.user.model.result.SessionConfigResult;
import im.zhaojun.zfile.module.user.service.PasswordPolicyService;
import im.zhaojun.zfile.module.user.service.UserAccountIdentifierService;
import im.zhaojun.zfile.module.user.service.UserService;
import im.zhaojun.zfile.module.user.service.login.ImgVerifyCodeService;
import im.zhaojun.zfile.module.user.service.login.LoginSecurityStateService;
import im.zhaojun.zfile.module.user.service.login.LoginService;
import im.zhaojun.zfile.module.user.service.login.PasskeyLoginService;
import im.zhaojun.zfile.module.user.service.login.PasswordTransferCryptoService;
import im.zhaojun.zfile.module.user.service.login.SessionLoginSupport;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.user.service.ExternalAccountPolicy;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.*;

@Slf4j
@Tag(name = "用户接口")
@ApiSort(6)
@RestController
@RequestMapping("/user")
public class UserController {

    @Resource
    private UserService userService;

    @Resource
    private UserAccountIdentifierService userAccountIdentifierService;

    @Resource
    private LoginService loginService;

    @Resource
    private EmailLoginService emailLoginService;

    @Resource
    private LoginSecurityStateService loginSecurityStateService;

    @Resource
    private SystemConfigService systemConfigService;

    @Resource
    private ImgVerifyCodeService imgVerifyCodeService;

    @Resource
    private PasskeyLoginService passkeyLoginService;

    @Resource
    private PasswordTransferCryptoService passwordTransferCryptoService;

    @Resource
    private SessionLoginSupport sessionLoginSupport;

    @Resource
    private AuditLogService auditLogService;

    @Resource
    private PasswordPolicyService passwordPolicyService;

    @Resource
    private ExternalAccountPolicy externalAccountPolicy;

    @ApiOperationSupport(order = 0)
    @Operation(summary = "校验安全登录入口")
    @GetMapping("/login/entry/validate")
    public AjaxJson<Void> validateLoginEntry(@RequestParam(value = "entry", required = false, defaultValue = "") String entry) {
        requireSecureLoginEntry(entry);
        return AjaxJson.getSuccess();
    }

    @ApiOperationSupport(order = 1, ignoreParameters = {"zfile-token"})
    @Operation(summary = "登录")
    @ApiLimit(timeout = 60, maxCount = 10)
    @LoginLogging(method = "PASSWORD")
    public AjaxJson<LoginResult> doLogin(@Valid @RequestBody UserLoginRequest userLoginRequest) {
        userLoginRequest.setPassword(passwordTransferCryptoService.decryptIfEncrypted(userLoginRequest.getPassword()));
        User user = loginService.authenticate(userLoginRequest);
        LoginResult loginResult = sessionLoginSupport.login(user.getId(), userLoginRequest.getSessionExpireMinutes(), LoginType.PASSWORD);
        loginResult.setPasswordExpired(passwordPolicyService.isPasswordExpired(user));
        if (log.isDebugEnabled()) {
            long timeoutSeconds = systemConfigService.calculateSessionTimeoutSeconds(userLoginRequest.getSessionExpireMinutes());
            log.debug("用户 {} 登录成功，会话有效期: {}", user.getUsername(), DateUtils.formatDuration(timeoutSeconds * 1000L));
        }
        return AjaxJson.getSuccess("登录成功", loginResult);
    }

    @GetMapping("/login/email/config")
    @Operation(summary = "获取邮箱验证码登录状态")
    public AjaxJson<Boolean> getEmailLoginConfig(@RequestParam(defaultValue = "") String entry) {
        requireSecureLoginEntry(entry);
        return AjaxJson.getSuccessData(emailLoginService.isEnabled());
    }

    @PostMapping("/login/email/code")
    @ApiLimit(timeout = 60, maxCount = 5)
    @DemoDisable
    @Operation(summary = "发送登录验证码")
    public AjaxJson<Void> sendEmailLoginCode(@Valid @RequestBody SendAccountEmailCodeRequest request,
                                             @RequestParam(defaultValue = "") String entry) {
        requireSecureLoginEntry(entry);
        emailLoginService.sendCode(request.getEmail(), ClientIpUtils.getRequiredClientIp());
        return AjaxJson.getSuccess("如果此邮箱已绑定可登录的账号，验证码将发送到该邮箱");
    }

    @PostMapping("/login/email/confirm")
    @LoginLogging(method = "EMAIL")
    @ApiLimit(timeout = 60, maxCount = 10)
    @Operation(summary = "使用邮箱验证码登录")
    public AjaxJson<LoginResult> loginByEmail(@Valid @RequestBody EmailLoginRequest request,
                                              @RequestParam(defaultValue = "") String entry) {
        requireSecureLoginEntry(entry);
        User user = emailLoginService.authenticate(request);
        LoginResult result = sessionLoginSupport.login(user.getId(), request.getSessionExpireMinutes(), LoginType.EMAIL);
        result.setPasswordExpired(passwordPolicyService.isPasswordExpired(user));
        return AjaxJson.getSuccess("登录成功", result);
    }

    @ApiOperationSupport(order = 1)
    @Operation(summary = "获取登录密码加密公钥")
    @GetMapping("/login/password-public-key")
    public AjaxJson<LoginPasswordPublicKeyResult> getLoginPasswordPublicKey(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate, max-age=0");
        response.setHeader("Pragma", "no-cache");
        return AjaxJson.getSuccessData(passwordTransferCryptoService.getPublicKey());
    }

    @ApiOperationSupport(order = 2)
    @Operation(summary = "获取会话配置")
    @GetMapping("/login/session-config")
    public AjaxJson<SessionConfigResult> getSessionConfig() {
        SystemConfigDTO systemConfig = systemConfigService.requireSessionConfig();
        SessionConfigResult result = new SessionConfigResult();
        result.setExpireOptions(systemConfig.getSessionExpireOptions());
        result.setExpireDefault(systemConfig.getSessionExpireDefault());
        return AjaxJson.getSuccessData(result);
    }

    @ApiOperationSupport(order = 3)
    @Operation(summary = "注销")
    @PostMapping("/logout")
    public AjaxJson<Void> logout() {
        User currentUser = ZFileAuthUtil.getCurrentUser();
        Integer userId = ZFileAuthUtil.getCurrentUserId();
        try {
            StpUtil.logout();
            auditLogService.success(AuditLogActionEnum.LOGOUT, "USER", userId,
                    currentUser == null ? null : currentUser.getUsername(), "用户注销");
        } catch (RuntimeException e) {
            auditLogService.fail(AuditLogActionEnum.LOGOUT, "USER", userId,
                    currentUser == null ? null : currentUser.getUsername(), "注销失败");
            throw e;
        }
        return AjaxJson.getSuccess("注销成功");
    }

    @ApiOperationSupport(order = 4)
    @Operation(summary = "获取登录验证方式")
    @GetMapping("/login/verify-mode")
    public AjaxJson<LoginVerifyStateResult> loginVerifyMode(String username) {
        User user = userAccountIdentifierService.resolveLoginUser(username);
        LoginVerifyStateResult verifyState = loginSecurityStateService.buildVerifyState(
                user == null ? username : user.getUsername());
        return AjaxJson.getSuccessData(verifyState);
    }


    @ApiOperationSupport(order = 4)
    @Operation(summary = "获取图形验证码")
    @GetMapping("/login/captcha")
    public AjaxJson<LoginVerifyImgResult> captcha() {
        LoginVerifyImgResult loginVerifyImgResult = imgVerifyCodeService.generatorCaptcha();
        return AjaxJson.getSuccessData(loginVerifyImgResult);
    }


    @ApiOperationSupport(order = 5)
    @Operation(summary = "检测是否已登录")
    @GetMapping("/login/check")
    public AjaxJson<CheckLoginResult> checkLogin() {
        CheckLoginResult checkLoginResult = new CheckLoginResult();
        checkLoginResult.setIsLogin(StpUtil.isLogin());
        if (checkLoginResult.getIsLogin()) {
            checkLoginResult.setIsAdmin(StpUtil.hasRole("admin"));
            if (Boolean.TRUE.equals(checkLoginResult.getIsAdmin())) {
                checkLoginResult.setAdminLoginRedirect(systemConfigService.getSystemConfig().getAdminLoginRedirect());
            }
            User currentUser = ZFileAuthUtil.getCurrentUser();
            if (currentUser != null) {
                checkLoginResult.setNickname(currentUser.getNickname());
                checkLoginResult.setUsername(currentUser.getUsername());
                checkLoginResult.setLoginPolicy(currentUser.getLoginPolicy());
                checkLoginResult.setPasswordExpired(passwordPolicyService.isPasswordExpired(currentUser));
                externalAccountPolicy.fillCheckLogin(checkLoginResult, currentUser.getId());
            }
        }

        return AjaxJson.getSuccessData(checkLoginResult);
    }

    @SaCheckLogin
    @ApiOperationSupport(order = 6)
    @PostMapping("/updatePwd")
    @Operation(summary = "修改用户密码")
    @ResponseBody
    @DemoDisable
    public AjaxJson<Void> updatePwd(@RequestBody @Valid UpdateUserPwdRequest updateUserPwdRequest) {
        updateUserPwdRequest.setOldPassword(passwordTransferCryptoService.decryptIfEncrypted(updateUserPwdRequest.getOldPassword()));
        updateUserPwdRequest.setNewPassword(passwordTransferCryptoService.decryptIfEncrypted(updateUserPwdRequest.getNewPassword()));
        updateUserPwdRequest.setConfirmPassword(passwordTransferCryptoService.decryptIfEncrypted(updateUserPwdRequest.getConfirmPassword()));
        userService.updatePasswordById(ZFileAuthUtil.getCurrentUserId(), updateUserPwdRequest);
        return AjaxJson.getSuccess();
    }

    // ========== Passkey 登录相关接口 ==========

    @ApiOperationSupport(order = 9)
    @Operation(summary = "获取 Passkey 登录配置", description = "用于登录页判断是否自动启用 Passkey（Conditional UI）")
    @GetMapping("/login/passkey/config")
    public AjaxJson<PasskeyLoginConfigResult> getPasskeyLoginConfig(@RequestParam(value = "entry", required = false, defaultValue = "") String entry) {
        requireSecureLoginEntry(entry);

        boolean passkeyEnabled = passkeyLoginService.isPasskeyEnabled();

        PasskeyLoginConfigResult result = new PasskeyLoginConfigResult();
        result.setEnable(passkeyEnabled);
        result.setAutoLogin(passkeyEnabled
                && BooleanUtils.isTrue(systemConfigService.getSystemConfig().getPasskeyAutoLogin()));
        return AjaxJson.getSuccessData(result);
    }

    @ApiOperationSupport(order = 11)
    @Operation(summary = "开始 Passkey 登录", description = "获取 WebAuthn 认证选项，用于调用 navigator.credentials.get()")
    @GetMapping("/login/passkey/start")
    @ApiLimit(timeout = 60, maxCount = 10)
    public AjaxJson<PasskeyAssertionOptionsResult> startPasskeyLogin(@RequestParam(value = "entry", required = false, defaultValue = "") String entry,
                                                                     @RequestParam(required = false) String username) {
        requireSecureLoginEntry(entry);

        PasskeyAssertionOptionsResult options = StringUtils.isBlank(username)
                ? passkeyLoginService.startAssertionUserless()
                : passkeyLoginService.startLoginAssertion(username);
        return AjaxJson.getSuccessData(options);
    }

    @ApiOperationSupport(order = 12)
    @Operation(summary = "完成 Passkey 登录", description = "验证客户端返回的凭证并完成登录")
    @PostMapping("/login/passkey/finish")
    @ApiLimit(timeout = 60, maxCount = 10)
    public AjaxJson<LoginResult> finishPasskeyLogin(@RequestParam(value = "entry", required = false, defaultValue = "") String entry,
                                                    @Valid @RequestBody PasskeyLoginRequest request) {
        requireSecureLoginEntry(entry);
        LoginResult loginResult = passkeyLoginService.finishAssertion(request, request.getSessionExpireMinutes());
        return AjaxJson.getSuccess("登录成功", loginResult);
    }

    private void requireSecureLoginEntry(String entry) {
        String secureLoginEntry = systemConfigService.getSystemConfig().getSecureLoginEntry();
        if (!LoginEntryPathUtils.matchesSecureLoginEntry(secureLoginEntry, entry)) {
            throw new BizException(ErrorCode.BIZ_NOT_FOUND, "安全登录入口不正确");
        }
    }

}