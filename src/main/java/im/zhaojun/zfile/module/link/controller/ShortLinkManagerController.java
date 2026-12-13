package im.zhaojun.zfile.module.link.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.DateUtils;
import im.zhaojun.zfile.core.util.ExcelExportUtils;
import im.zhaojun.zfile.core.util.ExcelExportUtils.Column;
import im.zhaojun.zfile.module.link.cache.LinkRateLimiterCache;
import im.zhaojun.zfile.module.link.model.dto.CacheInfo;
import im.zhaojun.zfile.module.link.model.request.BatchDeleteRequest;
import im.zhaojun.zfile.module.link.model.request.QueryShortLinkLogRequest;
import im.zhaojun.zfile.module.link.model.request.ShortLinkResult;
import im.zhaojun.zfile.module.link.service.ShortLinkService;
import im.zhaojun.zfile.module.user.util.UserDisplayNameUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.List;

/**
 * 短链管理接口
 *
 * @author zhaojun
 */
@Tag(name = "直链管理")
@ApiSort(7)
@Controller
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class ShortLinkManagerController {

    private static final List<Column<ShortLinkResult>> EXPORT_COLUMNS = List.of(
            new Column<>("ID", 8, ShortLinkResult::getId),
            new Column<>("创建用户", 24, r -> UserDisplayNameUtils.resolveDisplayName(r.getUsername(), r.getNickname())),
            new Column<>("存储源名称", 30, ShortLinkResult::getStorageName),
            new Column<>("存储源类型", 15, ShortLinkResult::getStorageTypeStr),
            new Column<>("短链 key", 15, ShortLinkResult::getShortKey),
            new Column<>("文件路径", 50, ShortLinkResult::getUrl),
            new Column<>("创建时间", 20, r -> DateUtils.formatDateTime(r.getCreateDate())),
            new Column<>("过期时间", 20, r -> DateUtils.formatDateTime(r.getExpireDate())));

    private final ShortLinkService shortLinkService;

    private final LinkRateLimiterCache linkRateLimiterCache;


    @ApiOperationSupport(order = 1)
    @GetMapping("/link/list")
    @Operation(summary = "搜索短链")
    @ResponseBody
    public AjaxJson<List<ShortLinkResult>> list(@ModelAttribute QueryShortLinkLogRequest queryObj) {
        Page<ShortLinkResult> resultPage = shortLinkService.getAdminShortLinkList(queryObj);
        return AjaxJson.getPageData(resultPage.getTotal(), resultPage.getRecords());
    }

    @ApiOperationSupport(order = 2)
    @DeleteMapping("/link/delete/{id}")
    @Operation(summary = "删除短链")
    @Parameter(in = ParameterIn.PATH, name = "id", description = "短链 id", required = true, schema = @Schema(type = "integer"))
    @ResponseBody
    @DemoDisable
    public AjaxJson<Void> deleteById(@PathVariable Integer id) {
        shortLinkService.removeById(id);
        return AjaxJson.getSuccess();
    }


    @ApiOperationSupport(order = 3)
    @PostMapping("/link/delete/batch")
    @ResponseBody
    @Operation(summary = "批量删除短链")
    @DemoDisable
    public AjaxJson<Void> batchDelete(@Valid @RequestBody BatchDeleteRequest batchDeleteRequest) {
        shortLinkService.removeBatchByIds(batchDeleteRequest.getIds());
        return AjaxJson.getSuccess();
    }

    @ApiOperationSupport(order = 4)
    @GetMapping("/link/export")
    @ResponseBody
    @Operation(summary = "导出短链", description = "按当前查询条件导出全部短链记录")
    public void exportExcel(@ModelAttribute QueryShortLinkLogRequest queryObj, HttpServletResponse response) throws IOException {
        ExcelExportUtils.write(response, "短链列表", EXPORT_COLUMNS, shortLinkService.getAdminShortLinkExportList(queryObj));
    }


    @ApiOperationSupport(order = 5)
    @GetMapping("/link/limit/info")
    @ResponseBody
    @Operation(summary = "查询直链和短链的单 IP 请求计数")
    public AjaxJson<List<CacheInfo<String, Integer>>> getLinkLimitInfo() {
        return AjaxJson.getSuccessData(linkRateLimiterCache.getCacheInfo());
    }

    @ApiOperationSupport(order = 6)
    @DeleteMapping("/link/deleteExpireLink")
    @Operation(summary = "删除过期短链")
    @ResponseBody
    @DemoDisable
    public AjaxJson<Integer> deleteExpireLink() {
        int updateRows = shortLinkService.deleteExpireLink();
        return AjaxJson.getSuccessData(updateRows);
    }

}