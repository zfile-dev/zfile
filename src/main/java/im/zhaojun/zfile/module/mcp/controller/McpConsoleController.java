package im.zhaojun.zfile.module.mcp.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.mcp.McpConsoleService;
import im.zhaojun.zfile.module.mcp.McpKeyService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.*;

@SaCheckLogin
@RestController
@RequestMapping("/api/mcp-console")
@RequiredArgsConstructor
public class McpConsoleController {

    private final McpKeyService keys;

    private final McpConsoleService console;

    @GetMapping("/available")
    public AjaxJson<Boolean> available() {
        return AjaxJson.getSuccessData(console.available());
    }

    @GetMapping
    public AjaxJson<McpConsoleService.Workspace> overview(HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return AjaxJson.getSuccessData(console.workspace(console.actor()));
    }

    @PostMapping("/keys")
    @DemoDisable
    public AjaxJson<McpKeyService.CreatedKey> create(@RequestBody McpKeyService.Spec spec, HttpServletResponse response) {
        int actor = console.actor();
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        console.validate(actor, spec);
        return AjaxJson.getSuccessData(keys.create(actor, spec));
    }

    @PutMapping("/keys/{id}")
    @DemoDisable
    public AjaxJson<Void> edit(@PathVariable int id, @RequestBody McpKeyService.Spec spec) {
        int actor = console.actor();
        if (spec.grant() != null) {
            console.validate(actor, spec);
        }
        keys.edit(actor, id, spec);
        return AjaxJson.getSuccess();
    }

    @PostMapping("/keys/{id}/rotate")
    @DemoDisable
    public AjaxJson<McpKeyService.CreatedKey> rotate(@PathVariable int id, @RequestParam int revision,
                                                      HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return AjaxJson.getSuccessData(keys.rotate(console.actor(), id, revision));
    }

    @PostMapping("/keys/{id}/state")
    @DemoDisable
    public AjaxJson<Void> state(@PathVariable int id, @RequestParam int revision, @RequestParam String action) {
        keys.changeState(console.actor(), id, revision, action);
        return AjaxJson.getSuccess();
    }

}