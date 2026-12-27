package im.zhaojun.zfile.module.mcp.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.mcp.McpAdminService;
import im.zhaojun.zfile.module.mcp.McpLicenseTier;
import im.zhaojun.zfile.module.mcp.extension.McpLicenseEvaluator;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@SaCheckLogin
@SaCheckRole("admin")
@RestController
@RequestMapping("/api/admin/mcp")
@RequiredArgsConstructor
public class McpAdminController {

    private final McpAdminService admin;

    private final McpLicenseEvaluator licenses;

    @GetMapping("/config")
    public AjaxJson<McpAdminService.Config> config() {
        return AjaxJson.getSuccessData(admin.getConfig());
    }

    @PutMapping("/config")
    @DemoDisable
    public AjaxJson<Void> update(@RequestBody McpAdminService.Update request) {
        admin.update(request, licenses.satisfies(McpLicenseTier.PRO));
        return AjaxJson.getSuccess();
    }

}