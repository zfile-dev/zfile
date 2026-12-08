package im.zhaojun.zfile.module.share.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.ExcelExportUtils;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.share.model.dto.SharePermissionDTO;
import im.zhaojun.zfile.module.share.model.request.BatchDeleteShareRequest;
import im.zhaojun.zfile.module.share.model.request.BatchUpdateSharePermissionRequest;
import im.zhaojun.zfile.module.share.model.request.ShareLinkListRequest;
import im.zhaojun.zfile.module.share.model.request.UpdateShareIgnoreFolderPasswordRequest;
import im.zhaojun.zfile.module.share.model.result.ShareLinkResult;
import im.zhaojun.zfile.module.share.service.ShareLinkService;
import im.zhaojun.zfile.module.share.util.ShareLinkFormatUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.List;

/**
 * 管理员分享文件相关接口.
 */
@Tag(name = "分享管理模块")
@ApiSort(31)
@RestController
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin/share")
public class ShareFileManagerController {

    @Resource
    private ShareLinkService shareLinkService;

    @Resource
    private SystemConfigService systemConfigService;

    @ApiOperationSupport(order = 1)
    @Operation(summary = "分页查询分享列表", description = "管理员查看所有分享记录")
    @GetMapping("/list")
    public AjaxJson<List<ShareLinkResult>> getShareList(@Valid @ModelAttribute ShareLinkListRequest request) {
        Page<ShareLinkResult> result = shareLinkService.getAdminShareList(request);
        return AjaxJson.getPageData(result.getTotal(), result.getRecords());
    }

    @ApiOperationSupport(order = 2)
    @Operation(summary = "批量删除分享", description = "管理员按分享 key 批量删除分享记录")
    @PostMapping("/delete/batch")
    @DemoDisable
    public AjaxJson<Void> batchDelete(@Valid @RequestBody BatchDeleteShareRequest batchDeleteShareRequest) {
        shareLinkService.deleteBatchByShareKeys(batchDeleteShareRequest.getShareKeys());
        return AjaxJson.getSuccess();
    }

    @ApiOperationSupport(order = 5)
    @Operation(summary = "更新分享是否忽略文件夹密码",
            description = "管理员切换指定分享的「忽略文件夹密码」属性；不影响该用户的权限位")
    @PatchMapping("/{shareKey}/ignore-folder-password")
    @DemoDisable
    public AjaxJson<Void> updateIgnoreFolderPassword(
            @PathVariable String shareKey,
            @Valid @RequestBody UpdateShareIgnoreFolderPasswordRequest request) {
        shareLinkService.updateIgnoreFolderPassword(shareKey, request.getIgnoreFolderPassword());
        return AjaxJson.getSuccess();
    }

    @ApiOperationSupport(order = 7)
    @Operation(summary = "更新分享权限",
            description = "管理员修改指定分享的预览、下载、批量下载和打包下载权限，不能超出创建者在该存储源的当前权限")
    @PutMapping("/{shareKey}/permission")
    @DemoDisable
    public AjaxJson<Void> updatePermission(
            @PathVariable String shareKey,
            @Valid @RequestBody SharePermissionDTO request) {
        shareLinkService.updatePermission(shareKey, request);
        return AjaxJson.getSuccess();
    }

    @ApiOperationSupport(order = 8)
    @Operation(summary = "批量更新分享权限",
            description = "管理员将多个分享更新为同一组权限；任一分享不存在或超出其创建者的当前权限时整批不更新")
    @PutMapping("/permission/batch")
    @DemoDisable
    public AjaxJson<Integer> batchUpdatePermission(@Valid @RequestBody BatchUpdateSharePermissionRequest request) {
        int count = shareLinkService.batchUpdatePermission(request.getShareKeys(), request.getPermission());
        return AjaxJson.getSuccessData(count);
    }

    @ApiOperationSupport(order = 3)
    @Operation(summary = "导出分享列表", description = "按当前查询条件导出全部分享记录")
    @GetMapping("/export")
    public void exportExcel(@ModelAttribute ShareLinkListRequest request, HttpServletResponse response)
            throws IOException {
        List<ShareLinkResult> records = shareLinkService.getAdminShareExportList(request);
        ExcelExportUtils.write(response, "分享列表",
                ShareLinkFormatUtils.exportColumns(systemConfigService.getAxiosFromDomainOrSetting(), true), records);
    }

    @ApiOperationSupport(order = 4)
    @Operation(summary = "清理过期分享", description = "删除所有已过期的分享记录")
    @DeleteMapping("/expired")
    @DemoDisable
    public AjaxJson<Integer> deleteExpiredShares() {
        int deletedCount = shareLinkService.deleteExpiredLinks();
        return AjaxJson.getSuccessData(deletedCount);
    }

    @ApiOperationSupport(order = 6)
    @Operation(summary = "清空全部分享", description = "删除全站所有分享记录（不限是否过期）")
    @DeleteMapping("/all")
    @DemoDisable
    public AjaxJson<Integer> deleteAllShares() {
        int deletedCount = shareLinkService.deleteAllLinks();
        return AjaxJson.getSuccessData(deletedCount);
    }

}