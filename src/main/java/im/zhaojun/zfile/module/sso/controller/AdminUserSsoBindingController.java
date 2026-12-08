package im.zhaojun.zfile.module.sso.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.sso.model.response.UserSsoBindingResponse;
import im.zhaojun.zfile.module.sso.service.UserSsoBindingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 管理员用户 SSO 绑定管理接口。
 */
@Tag(name = "管理员用户 SSO 绑定")
@RestController
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin/user/{userId}/sso/bindings")
@RequiredArgsConstructor
public class AdminUserSsoBindingController {

    private final UserSsoBindingService userSsoBindingService;

    /**
     * 查询指定用户外部账号绑定。
     *
     * @param   userId
     *          用户 ID
     * @return  绑定列表
     */
    @GetMapping
    @Operation(summary = "查询用户 SSO 绑定")
    public AjaxJson<List<UserSsoBindingResponse>> list(@PathVariable Integer userId) {
        return AjaxJson.getSuccessData(userSsoBindingService.listByUserId(userId));
    }

    /**
     * 管理员强制解绑用户外部账号。
     *
     * @param   userId
     *          用户 ID
     * @param   bindingId
     *          绑定 ID
     * @return  操作结果
     */
    @DeleteMapping("/{bindingId}")
    @Operation(summary = "管理员强制解绑用户 SSO 账号")
    @DemoDisable
    public AjaxJson<Void> unbind(@PathVariable Integer userId, @PathVariable Integer bindingId) {
        userSsoBindingService.adminUnbind(userId, bindingId);
        return AjaxJson.getSuccess("外部账号已解绑");
    }

}