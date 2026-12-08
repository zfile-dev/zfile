package im.zhaojun.zfile.module.registration.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.ClientIpUtils;
import im.zhaojun.zfile.module.registration.model.request.GenerateInviteBatchRequest;
import im.zhaojun.zfile.module.registration.model.request.UpdateRegistrationConfigRequest;
import im.zhaojun.zfile.module.registration.model.result.GenerateInviteBatchResult;
import im.zhaojun.zfile.module.registration.model.result.RegistrationConfigResult;
import im.zhaojun.zfile.module.registration.model.result.RegistrationInviteBatchResult;
import im.zhaojun.zfile.module.registration.model.result.RegistrationInviteCodeResult;
import im.zhaojun.zfile.module.registration.model.result.RegistrationInviteUsageResult;
import im.zhaojun.zfile.module.registration.service.RegistrationConfigService;
import im.zhaojun.zfile.module.registration.service.RegistrationInviteService;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "注册管理")
@RestController
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin/registration")
public class AdminRegistrationController {

    @Resource
    private RegistrationConfigService registrationConfigService;

    @Resource
    private RegistrationInviteService registrationInviteService;

    @GetMapping("/config")
    @Operation(summary = "获取注册配置")
    public AjaxJson<RegistrationConfigResult> getConfig() {
        return AjaxJson.getSuccessData(registrationConfigService.getAdminConfig());
    }

    @PutMapping("/config")
    @DemoDisable
    @Operation(summary = "更新注册配置")
    public AjaxJson<Void> updateConfig(@Valid @RequestBody UpdateRegistrationConfigRequest request,
                                       HttpServletRequest httpServletRequest) {
        registrationConfigService.updateConfig(request, ClientIpUtils.getClientIp(httpServletRequest));
        return AjaxJson.getSuccess();
    }

    @PostMapping("/invite-batches")
    @DemoDisable
    @Operation(summary = "生成邀请码批次")
    public AjaxJson<GenerateInviteBatchResult> generateInviteBatch(
            @Valid @RequestBody GenerateInviteBatchRequest request) {
        return AjaxJson.getSuccessData(
                registrationInviteService.generateBatch(request, ZFileAuthUtil.getCurrentUserId()));
    }

    @GetMapping("/invite-batches")
    @Operation(summary = "查询邀请码批次")
    public AjaxJson<List<RegistrationInviteBatchResult>> listInviteBatches() {
        return AjaxJson.getSuccessData(registrationInviteService.listBatches());
    }

    @PutMapping("/invite-batches/{batchId}/enabled")
    @DemoDisable
    @Operation(summary = "修改邀请码批次启用状态")
    public AjaxJson<Void> updateInviteBatchEnabled(@PathVariable Integer batchId,
                                                    @RequestParam boolean enabled) {
        registrationInviteService.updateBatchEnabled(batchId, enabled);
        return AjaxJson.getSuccess();
    }

    @GetMapping("/invite-batches/{batchId}/codes")
    @Operation(summary = "查询批次内邀请码")
    public AjaxJson<List<RegistrationInviteCodeResult>> listInviteCodes(@PathVariable Integer batchId) {
        return AjaxJson.getSuccessData(registrationInviteService.listCodes(batchId));
    }

    @GetMapping("/invite-codes/{codeId}/usages")
    @Operation(summary = "查询邀请码使用记录")
    public AjaxJson<List<RegistrationInviteUsageResult>> listInviteCodeUsages(@PathVariable Integer codeId) {
        return AjaxJson.getSuccessData(registrationInviteService.listUsages(codeId));
    }

    @PutMapping("/invite-codes/{codeId}/revoked")
    @DemoDisable
    @Operation(summary = "修改单个邀请码撤销状态")
    public AjaxJson<Void> updateInviteCodeRevoked(@PathVariable Integer codeId,
                                                   @RequestParam boolean revoked) {
        registrationInviteService.updateCodeRevoked(codeId, revoked);
        return AjaxJson.getSuccess();
    }

    @DeleteMapping("/invite-codes/{codeId}")
    @DemoDisable
    @Operation(summary = "删除单个邀请码")
    public AjaxJson<Void> deleteInviteCode(@PathVariable Integer codeId) {
        registrationInviteService.deleteCode(codeId);
        return AjaxJson.getSuccess();
    }

    @DeleteMapping("/invite-batches/{batchId}")
    @DemoDisable
    @Operation(summary = "删除邀请码批次")
    public AjaxJson<Void> deleteInviteBatch(@PathVariable Integer batchId) {
        registrationInviteService.deleteBatch(batchId);
        return AjaxJson.getSuccess();
    }

}