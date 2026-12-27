package im.zhaojun.zfile.module.permission.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.permission.model.result.SimplePermissionGroupResult;
import im.zhaojun.zfile.module.permission.service.PermissionCatalogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "权限模块")
@ApiSort(6)
@RestController
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin/permission")
@RequiredArgsConstructor
public class PermissionController {

    private final PermissionCatalogService catalog;

    @Operation(summary = "获取权限列表（简化分组结构）")
    @GetMapping("listSimpleGrouped")
    public AjaxJson<List<SimplePermissionGroupResult>> listSimpleGrouped() {
        return AjaxJson.getSuccessData(catalog.listSimpleGrouped());
    }

}