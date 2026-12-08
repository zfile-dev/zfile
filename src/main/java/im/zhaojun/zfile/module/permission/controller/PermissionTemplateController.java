package im.zhaojun.zfile.module.permission.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.permission.model.entity.PermissionTemplate;
import im.zhaojun.zfile.module.permission.model.request.SavePermissionTemplateRequest;
import im.zhaojun.zfile.module.permission.service.PermissionTemplateService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 权限快捷模板管理接口。
 *
 * @author zhaojun
 */
@Tag(name = "权限模块-权限模板")
@ApiSort(7)
@RestController
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin/permission-template")
public class PermissionTemplateController {

    @Resource
    private PermissionTemplateService permissionTemplateService;

    @ApiOperationSupport(order = 1)
    @Operation(summary = "获取权限模板列表")
    @GetMapping("/list")
    public AjaxJson<List<PermissionTemplate>> list() {
        return AjaxJson.getSuccessData(permissionTemplateService.list());
    }

    @ApiOperationSupport(order = 2)
    @Operation(summary = "新增 / 编辑权限模板", description = "按 id 是否存在区分新增或编辑")
    @PostMapping("/save")
    @DemoDisable
    public AjaxJson<Integer> save(@RequestBody SavePermissionTemplateRequest request) {
        return AjaxJson.getSuccessData(permissionTemplateService.save(request));
    }

    @ApiOperationSupport(order = 3)
    @Operation(summary = "删除权限模板")
    @Parameter(in = ParameterIn.PATH, name = "id", description = "模板 id", required = true, schema = @Schema(type = "integer"))
    @DeleteMapping("/{id}")
    @DemoDisable
    public AjaxJson<Void> delete(@PathVariable Integer id) {
        permissionTemplateService.delete(id);
        return AjaxJson.getSuccess();
    }

}