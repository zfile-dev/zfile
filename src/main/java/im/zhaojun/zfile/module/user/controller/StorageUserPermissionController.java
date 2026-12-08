package im.zhaojun.zfile.module.user.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.storage.model.result.StoragePathItemResult;
import im.zhaojun.zfile.module.user.model.request.BrowseUserStorageRootPathRequest;
import im.zhaojun.zfile.module.user.model.request.SaveStorageUserPermissionRequest;
import im.zhaojun.zfile.module.user.model.response.StorageUserPermissionResponse;
import im.zhaojun.zfile.module.user.service.UserStorageRootPathBrowseService;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "用户管理-存储源视角权限分配")
@ApiSort(6)
@RestController
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin/storage")
public class StorageUserPermissionController {

    @Resource
    private UserStorageSourceService userStorageSourceService;

    @Resource
    private UserStorageRootPathBrowseService userStorageRootPathBrowseService;

    @ApiOperationSupport(order = 1)
    @Operation(summary = "获取存储源视角用户权限列表", description = "根据存储源 ID 获取所有用户对该存储源的权限明细")
    @Parameter(in = ParameterIn.PATH, name = "storageId", description = "存储源 id", required = true, schema = @Schema(type = "integer"))
    @GetMapping("/{storageId}/user-permission")
    public AjaxJson<StorageUserPermissionResponse> getUserPermission(@PathVariable Integer storageId) {
        return AjaxJson.getSuccessData(userStorageSourceService.getStoragePermissionDetail(storageId));
    }

    @ApiOperationSupport(order = 2)
    @Operation(summary = "保存存储源视角用户权限", description = "仅对该存储源做逐用户 upsert, 不影响其它存储源")
    @Parameter(in = ParameterIn.PATH, name = "storageId", description = "存储源 id", required = true, schema = @Schema(type = "integer"))
    @PostMapping("/{storageId}/user-permission")
    @DemoDisable
    public AjaxJson<Void> saveUserPermission(@PathVariable Integer storageId,
                                             @RequestBody SaveStorageUserPermissionRequest request) {
        request.setStorageSourceId(storageId);
        userStorageSourceService.saveStoragePermission(request);
        return AjaxJson.getSuccess();
    }

    @ApiOperationSupport(order = 3)
    @Operation(summary = "浏览用户授权根路径", description = "从已保存存储源的基础目录开始列出文件夹，不受当前管理员授权根路径影响")
    @Parameter(in = ParameterIn.PATH, name = "storageId", description = "存储源 id", required = true, schema = @Schema(type = "integer"))
    @PostMapping("/{storageId}/user-permission/browse-path")
    public AjaxJson<List<StoragePathItemResult>> browseUserPermissionRootPath(
            @PathVariable Integer storageId,
            @RequestBody(required = false) BrowseUserStorageRootPathRequest request) {
        String path = request == null ? null : request.getPath();
        return AjaxJson.getSuccessData(userStorageRootPathBrowseService.browse(storageId, path));
    }

}