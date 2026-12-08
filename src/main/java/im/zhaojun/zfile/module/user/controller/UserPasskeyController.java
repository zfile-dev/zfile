package im.zhaojun.zfile.module.user.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import im.zhaojun.zfile.module.user.model.request.PasskeyRegisterRequest;
import im.zhaojun.zfile.module.user.model.result.PasskeyCredentialCreationOptionsResult;
import im.zhaojun.zfile.module.user.model.result.PasskeyInfoResult;
import im.zhaojun.zfile.module.user.service.UserPasskeyService;
import im.zhaojun.zfile.module.user.service.login.PasskeyLoginService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 用户 Passkey 管理接口
 *
 * @author zhaojun
 */
@Slf4j
@Tag(name = "Passkey 管理接口")
@ApiSort(7)
@RestController
@RequestMapping("/user/passkey")
@SaCheckLogin
public class UserPasskeyController {

    @Resource
    private UserPasskeyService userPasskeyService;

    @Resource
    private PasskeyLoginService passkeyLoginService;

    @ApiOperationSupport(order = 0)
    @Operation(summary = "检查 Passkey 功能是否启用", description = "用于前端判断是否显示 Passkey 管理入口")
    @GetMapping("/enabled")
    public AjaxJson<Boolean> passkeyEnabled() {
        return AjaxJson.getSuccessData(passkeyLoginService.isPasskeyEnabled());
    }

    @ApiOperationSupport(order = 1)
    @Operation(summary = "开始 Passkey 注册", description = "获取 WebAuthn 注册选项，用于调用 navigator.credentials.create()")
    @GetMapping("/register/start")
    @DemoDisable
    public AjaxJson<PasskeyCredentialCreationOptionsResult> startRegistration() {
        Integer userId = ZFileAuthUtil.getCurrentUserId();
        PasskeyCredentialCreationOptionsResult options = userPasskeyService.startRegistration(userId);
        return AjaxJson.getSuccessData(options);
    }

    @ApiOperationSupport(order = 2)
    @Operation(summary = "完成 Passkey 注册", description = "验证客户端返回的凭证并绑定到当前用户")
    @PostMapping("/register/finish")
    @DemoDisable
    public AjaxJson<Void> finishRegistration(@Valid @RequestBody PasskeyRegisterRequest request) {
        Integer userId = ZFileAuthUtil.getCurrentUserId();
        userPasskeyService.finishRegistration(userId, request);
        return AjaxJson.getSuccess("Passkey 绑定成功");
    }

    @ApiOperationSupport(order = 3)
    @Operation(summary = "获取 Passkey 列表", description = "获取当前用户已绑定的所有 Passkey")
    @GetMapping("/list")
    public AjaxJson<List<PasskeyInfoResult>> listPasskeys() {
        Integer userId = ZFileAuthUtil.getCurrentUserId();
        List<PasskeyInfoResult> passkeys = userPasskeyService.listPasskeys(userId);
        return AjaxJson.getSuccessData(passkeys);
    }

    @ApiOperationSupport(order = 4)
    @Operation(summary = "删除 Passkey", description = "删除指定的 Passkey 凭证")
    @DeleteMapping("/{credentialId}")
    @DemoDisable
    public AjaxJson<Void> deletePasskey(
            @Parameter(description = "凭证 ID（Base64URL 编码）", required = true)
            @PathVariable String credentialId) {
        Integer userId = ZFileAuthUtil.getCurrentUserId();
        userPasskeyService.deletePasskey(userId, credentialId);
        return AjaxJson.getSuccess("Passkey 删除成功");
    }

}