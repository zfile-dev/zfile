package im.zhaojun.zfile.module.user.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.model.request.BatchLoginPolicyRequest;
import im.zhaojun.zfile.module.user.model.request.BatchUserPermissionRequest;
import im.zhaojun.zfile.module.user.model.request.CheckUserDuplicateRequest;
import im.zhaojun.zfile.module.user.model.request.CopyUserRequest;
import im.zhaojun.zfile.module.user.model.request.QueryUserRequest;
import im.zhaojun.zfile.module.user.model.request.SaveUserRequest;
import im.zhaojun.zfile.module.user.model.response.UserDetailResponse;
import im.zhaojun.zfile.module.user.model.response.UserOptionResponse;
import im.zhaojun.zfile.module.user.model.result.PasskeyInfoResult;
import im.zhaojun.zfile.module.user.model.result.TwoFAStatusResult;
import im.zhaojun.zfile.module.user.service.User2FAService;
import im.zhaojun.zfile.module.user.service.UserCommandService;
import im.zhaojun.zfile.module.user.service.UserPasskeyService;
import im.zhaojun.zfile.module.user.service.UserService;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import im.zhaojun.zfile.module.user.service.login.PasswordTransferCryptoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.Collection;
import java.util.List;

/**
 * 用户管理接口
 *
 * @author zhaojun
 */
@Tag(name = "用户管理")
@ApiSort(6)
@RestController
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin")
public class UserManagerController {

    @Resource
    private UserService userService;

    @Resource
    private UserStorageSourceService userStorageSourceService;

    @Resource
    private UserCommandService userCommandService;

    @Resource
    private User2FAService user2FAService;

    @Resource
    private UserPasskeyService userPasskeyService;

    @Resource
    private PasswordTransferCryptoService passwordTransferCryptoService;

    @ApiOperationSupport(order = 1)
    @GetMapping("/user/list")
    @Operation(summary = "用户列表")
    @ResponseBody
    public AjaxJson<Collection<UserDetailResponse>> list(@ModelAttribute QueryUserRequest queryObj) {
        List<UserDetailResponse> userList = userService.listUserDetail(queryObj);
        return AjaxJson.getSuccessData(userList);
    }

    @PostMapping("/user/login-policy/batch")
    @DemoDisable
    @Operation(summary = "批量调整登录方式")
    public AjaxJson<Void> batchLoginPolicy(@Valid @RequestBody BatchLoginPolicyRequest request) {
        userCommandService.updateLoginPolicies(request.userIds(), request.loginPolicy());
        return AjaxJson.getSuccess();
    }

    @PostMapping("/user/permissions/batch")
    @DemoDisable
    @Operation(summary = "批量调整用户在指定存储源上的操作权限")
    public AjaxJson<Void> batchPermissions(@Valid @RequestBody BatchUserPermissionRequest request) {
        userStorageSourceService.batchChangePermissions(request);
        return AjaxJson.getSuccess();
    }

    @GetMapping("/user/options")
    @Operation(summary = "用户筛选候选")
    public AjaxJson<List<UserOptionResponse>> options() {
        return AjaxJson.getSuccessData(userService.listUserOptions());
    }

    @ApiOperationSupport(order = 2)
    @PostMapping("/user/saveOrUpdate")
    @Operation(summary = "添加用户")
    @ResponseBody
    @DemoDisable
    public AjaxJson<User> saveOrUpdate(@RequestBody SaveUserRequest saveUserRequest) {
        saveUserRequest.setPassword(passwordTransferCryptoService.decryptIfEncrypted(saveUserRequest.getPassword()));
        return AjaxJson.getSuccessData(userService.saveOrUpdate(saveUserRequest));
    }

    @PostMapping("/user/{userId}/edit")
    @DemoDisable
    @Operation(summary = "编辑用户资料，仅更新列出的存储源授权，省略授权列表保留全部授权")
    public AjaxJson<User> editUser(@PathVariable Integer userId, @RequestBody SaveUserRequest request) {
        request.setId(userId);
        request.setMergeStoragePermissions(true);
        return saveOrUpdate(request);
    }

    @ApiOperationSupport(order = 3)
    @DeleteMapping("/user/delete/{id}")
    @Operation(summary = "删除用户")
    @ResponseBody
    @DemoDisable
    public AjaxJson<Integer> delete(@PathVariable("id") Integer id) {
        userCommandService.deleteById(id);
        return AjaxJson.getSuccessData(id);
    }

    @ApiOperationSupport(order = 5)
    @PostMapping("/user/enable/{id}")
    @Operation(summary = "启用用户")
    @ResponseBody
    @DemoDisable
    public AjaxJson<Integer> enable(@PathVariable Integer id) {
        userCommandService.updateUserEnable(id, true);
        return AjaxJson.getSuccessData(id);
    }

    @ApiOperationSupport(order = 6)
    @PostMapping("/user/disable/{id}")
    @Operation(summary = "禁用用户")
    @ResponseBody
    @DemoDisable
    public AjaxJson<Integer> disable(@PathVariable Integer id) {
        userCommandService.updateUserEnable(id, false);
        return AjaxJson.getSuccessData(id);
    }

    @ApiOperationSupport(order = 7)
    @GetMapping("/user/{id}")
    @Operation(summary = "获取用户信息")
    @ResponseBody
    public AjaxJson<UserDetailResponse> getUser(@PathVariable("id") Integer id) {
        UserDetailResponse user = userService.getUserDetailById(id);
        return AjaxJson.getSuccessData(user);
    }

    @ApiOperationSupport(order = 8)
    @GetMapping("/user/checkDuplicate")
    @Operation(summary = "检查用户名是否重复")
    @ResponseBody
    public AjaxJson<Boolean> checkDuplicate(@ModelAttribute CheckUserDuplicateRequest checkUserDuplicateRequest) {
        Integer id = checkUserDuplicateRequest.getId();
        String username = checkUserDuplicateRequest.getUsername();
        return AjaxJson.getSuccessData(userCommandService.checkDuplicateUsername(id, username));
    }

    @ApiOperationSupport(order = 9)
    @Operation(summary = "复制用户", description ="复制用户配置")
    @PostMapping("/user/copy")
    @DemoDisable
    public AjaxJson<Integer> copyStorage(@RequestBody @Valid CopyUserRequest copyUserRequest) {
        copyUserRequest.setToPassword(passwordTransferCryptoService.decryptIfEncrypted(copyUserRequest.getToPassword()));
        Integer id = userService.copy(copyUserRequest);
        return AjaxJson.getSuccessData(id);
    }

    @ApiOperationSupport(order = 10)
    @GetMapping("/user/{userId}/2fa/status")
    @Operation(summary = "获取用户 2FA 状态")
    @ResponseBody
    public AjaxJson<TwoFAStatusResult> getUser2FAStatus(@PathVariable("userId") Integer userId) {
        return AjaxJson.getSuccessData(user2FAService.getStatus(userId));
    }

    @ApiOperationSupport(order = 11)
    @DeleteMapping("/user/{userId}/2fa")
    @Operation(summary = "删除用户 2FA 配置")
    @ResponseBody
    @DemoDisable
    public AjaxJson<Void> deleteUser2FA(@PathVariable("userId") Integer userId) {
        user2FAService.disable(userId);
        return AjaxJson.getSuccess();
    }

    @ApiOperationSupport(order = 12)
    @GetMapping("/user/{userId}/passkey/list")
    @Operation(summary = "获取用户 Passkey 列表")
    @ResponseBody
    public AjaxJson<List<PasskeyInfoResult>> getUserPasskeyList(@PathVariable("userId") Integer userId) {
        return AjaxJson.getSuccessData(userPasskeyService.listPasskeys(userId));
    }

    @ApiOperationSupport(order = 13)
    @DeleteMapping("/user/{userId}/passkey/{credentialId}")
    @Operation(summary = "删除用户 Passkey")
    @ResponseBody
    @DemoDisable
    public AjaxJson<Void> deleteUserPasskey(@PathVariable("userId") Integer userId,
                                            @PathVariable("credentialId") String credentialId) {
        userPasskeyService.deletePasskey(userId, credentialId);
        return AjaxJson.getSuccess();
    }

}