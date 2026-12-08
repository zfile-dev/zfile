package im.zhaojun.zfile.module.diagnostic.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.diagnostic.model.request.SystemDiagnosticRequest;
import im.zhaojun.zfile.module.diagnostic.model.request.SystemDiagnosticRetryRequest;
import im.zhaojun.zfile.module.diagnostic.model.result.SystemDiagnosticResult;
import im.zhaojun.zfile.module.diagnostic.service.SystemDiagnosticTaskService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 管理员系统诊断接口。
 *
 * @author zhaojun
 */
@Tag(name = "系统诊断模块")
@RestController
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin/diagnostics")
public class SystemDiagnosticController {

    @Resource
    private SystemDiagnosticTaskService systemDiagnosticTaskService;

    @Resource
    private AuditLogService auditLogService;

    /**
     * 创建系统诊断任务，立即返回完整诊断项清单。
     *
     * @param   request
     *          诊断请求
     * @return  仅含占位诊断项的初始快照
     */
    @PostMapping("/start")
    @Operation(summary = "创建系统诊断任务")
    public AjaxJson<SystemDiagnosticResult> start(@RequestBody(required = false) SystemDiagnosticRequest request) {
        SystemDiagnosticResult result = systemDiagnosticTaskService.start(request);
        auditLogService.success(AuditLogActionEnum.DIAGNOSTIC_START, "DIAGNOSTIC", result.getTaskId(),
                result.getTaskId(), "启动系统诊断", diagnosticDetail(result));
        return AjaxJson.getSuccessData(result);
    }

    /**
     * 查询系统诊断任务进度。
     *
     * @param   taskId
     *          任务 ID
     * @return  当前诊断快照
     */
    @GetMapping("/progress")
    @Operation(summary = "查询系统诊断任务进度")
    public AjaxJson<SystemDiagnosticResult> progress(
            @Parameter(description = "诊断任务 ID") @RequestParam String taskId) {
        return AjaxJson.getSuccessData(systemDiagnosticTaskService.progress(taskId));
    }

    /**
     * 重试指定诊断项。
     *
     * @param   request
     *          重试请求
     * @return  重试提交后的诊断快照
     */
    @PostMapping("/retry")
    @Operation(summary = "重试指定诊断项")
    public AjaxJson<SystemDiagnosticResult> retry(@Valid @RequestBody SystemDiagnosticRetryRequest request) {
        SystemDiagnosticResult result = systemDiagnosticTaskService.retry(request);
        auditLogService.success(AuditLogActionEnum.DIAGNOSTIC_RETRY, "DIAGNOSTIC", result.getTaskId(),
                result.getTaskId(), "重试系统诊断", diagnosticDetail(result));
        return AjaxJson.getSuccessData(result);
    }

    /**
     * 停止系统诊断任务。
     *
     * @param   taskId
     *          任务 ID
     * @return  停止后的诊断快照
     */
    @PostMapping("/cancel")
    @Operation(summary = "停止系统诊断任务")
    public AjaxJson<SystemDiagnosticResult> cancel(
            @Parameter(description = "诊断任务 ID") @RequestParam String taskId) {
        SystemDiagnosticResult result = systemDiagnosticTaskService.cancel(taskId);
        auditLogService.success(AuditLogActionEnum.DIAGNOSTIC_CANCEL, "DIAGNOSTIC", taskId,
                taskId, "停止系统诊断", diagnosticDetail(result));
        return AjaxJson.getSuccessData(result);
    }

    private Map<String, Object> diagnosticDetail(SystemDiagnosticResult result) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("taskStatus", result.getTaskStatus());
        detail.put("totalCount", result.getTotalCount());
        detail.put("finishedCount", result.getFinishedCount());
        detail.put("failedCount", result.getFailedCount());
        return detail;
    }

}