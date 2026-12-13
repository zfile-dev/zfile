package im.zhaojun.zfile.module.mcp.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.mcp.McpAdminService;
import im.zhaojun.zfile.module.mcp.McpKeyService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.*;

@SaCheckLogin
@SaCheckRole("admin")
@RestController
@RequestMapping("/api/admin/mcp")
@RequiredArgsConstructor
public class McpAdminController {

    private final McpAdminService admin;

    private final McpKeyService keys;

    @GetMapping("/config")
    public AjaxJson<McpAdminService.Config> config() {
        return AjaxJson.getSuccessData(admin.getConfig());
    }

    @PutMapping("/config")
    @DemoDisable
    public AjaxJson<Void> update(@RequestBody McpAdminService.Update request) {
        admin.update(request);
        return AjaxJson.getSuccess();
    }

    @PostMapping("/key")
    @DemoDisable
    public AjaxJson<McpKeyService.CreatedKey> create(HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return AjaxJson.getSuccessData(keys.create());
    }

    @DeleteMapping("/key")
    @DemoDisable
    public AjaxJson<Void> delete() {
        keys.delete();
        return AjaxJson.getSuccess();
    }

}