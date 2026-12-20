package im.zhaojun.zfile.module.log.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import cn.hutool.core.collection.CollUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.OrderItem;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.model.request.PaginationRequest;
import im.zhaojun.zfile.core.model.request.QueryDateRange;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.link.model.request.BatchDeleteRequest;
import im.zhaojun.zfile.module.link.model.request.QueryDownloadLogRequest;
import im.zhaojun.zfile.module.log.convert.DownloadLogConvert;
import im.zhaojun.zfile.module.log.model.dto.DownloadStorageOptionDTO;
import im.zhaojun.zfile.module.log.model.entity.DownloadLog;
import im.zhaojun.zfile.module.log.model.result.DownloadLogResult;
import im.zhaojun.zfile.module.log.service.DownloadLogService;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 下载日志管理接口，管理直链、短链、代理下载、文件、分享和预览等全部下载类型的日志
 *
 * @author zhaojun
 */
@Tag(name = "下载日志管理")
@ApiSort(7)
@Controller
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin/download/log")
public class DownloadLogManagerController {

    private final StorageSourceService storageSourceService;

    private final DownloadLogConvert downloadLogConvert;

    private final DownloadLogService downloadLogService;

    public DownloadLogManagerController(StorageSourceService storageSourceService,
                                        DownloadLogConvert downloadLogConvert, DownloadLogService downloadLogService) {
        this.storageSourceService = storageSourceService;
        this.downloadLogConvert = downloadLogConvert;
        this.downloadLogService = downloadLogService;
    }

    @ApiOperationSupport(order = 1)
    @GetMapping("/list")
    @Operation(summary = "下载日志列表")
    @ResponseBody
    public AjaxJson<List<DownloadLogResult>> list(@ModelAttribute QueryDownloadLogRequest queryDownloadLogRequest) {
        queryDownloadLogRequest.validatePagination(PaginationRequest.ADMIN_MAX_LIMIT);
        Page<DownloadLog> pages = new Page<DownloadLog>(
                queryDownloadLogRequest.getPage(), queryDownloadLogRequest.getLimit())
                .addOrder(OrderItem.desc("create_time"), OrderItem.desc("id"));

        LambdaQueryWrapper<DownloadLog> queryWrapper = buildQueryWrapper(queryDownloadLogRequest);

        Page<DownloadLog> selectResult = downloadLogService.selectPage(pages, queryWrapper);

        Map<String, StorageSource> cache = new HashMap<>();
        List<DownloadLogResult> results = selectResult.getRecords().stream().map(model -> {
            String storageKey = model.getStorageKey();
            StorageSource storageSource = cache.computeIfAbsent(storageKey, storageSourceService::findByStorageKey);
            DownloadLogResult downloadLogResult = downloadLogConvert.entityToResultList(model, storageSource);
            downloadLogResult.setStorageName(DownloadLogService.storageDisplayName(
                    downloadLogResult.getStorageName(), storageKey, storageSource));
            return downloadLogResult;
        }).toList();
        downloadLogService.fillLinks(results);
        return AjaxJson.getPageData(selectResult.getTotal(), results);
    }


    @ApiOperationSupport(order = 2)
    @DeleteMapping("/delete/{id}")
    @Operation(summary = "删除下载日志")
    @Parameter(in = ParameterIn.PATH, name = "id", description = "下载日志 id", required = true, schema = @Schema(type = "integer"))
    @ResponseBody
    @DemoDisable
    public AjaxJson<Void> deleteById(@PathVariable Integer id) {
        downloadLogService.removeById(id);
        return AjaxJson.getSuccess();
    }


    @ApiOperationSupport(order = 3)
    @PostMapping("/delete/batch")
    @ResponseBody
    @Operation(summary = "批量删除下载日志")
    @DemoDisable
    public AjaxJson<Void> batchDelete(@Valid @RequestBody BatchDeleteRequest batchDeleteRequest) {
        List<Integer> ids = batchDeleteRequest.getIds();
        downloadLogService.removeBatchByIds(ids);
        return AjaxJson.getSuccess();
    }

    @ApiOperationSupport(order = 4)
    @PostMapping("/delete/batch/query")
    @ResponseBody
    @Operation(summary = "根据查询条件批量删除下载日志")
    @DemoDisable
    public AjaxJson<Void> batchDeleteBySearchParams(
            @RequestBody QueryDownloadLogRequest queryDownloadLogRequest,
            @RequestParam(defaultValue = "false") boolean confirmAll) {
        LambdaQueryWrapper<DownloadLog> query = buildQueryWrapper(queryDownloadLogRequest);
        if (query.isEmptyOfNormal() != confirmAll) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "请核对筛选条件，删除全部日志需要明确确认");
        }
        downloadLogService.deleteByQueryWrapper(query);
        return AjaxJson.getSuccess();
    }

    /**
     * 构造列表查询与按条件删除共用的查询条件，保证删除范围与列表展示结果一致。
     *
     * @param   request
     *          下载日志查询请求
     *
     * @return  查询条件
     */
    private LambdaQueryWrapper<DownloadLog> buildQueryWrapper(QueryDownloadLogRequest request) {
        LambdaQueryWrapper<DownloadLog> queryWrapper = new LambdaQueryWrapper<DownloadLog>()
                .eq(StringUtils.isNotEmpty(request.getStorageKey()), DownloadLog::getStorageKey, request.getStorageKey())
                .like(StringUtils.isNotEmpty(request.getPath()), DownloadLog::getPath, request.getPath())
                .in(CollUtil.isNotEmpty(request.getDownloadType()), DownloadLog::getDownloadType, request.getDownloadType())
                .like(StringUtils.isNotEmpty(request.getShortKey()), DownloadLog::getShortKey, request.getShortKey())
                .like(StringUtils.isNotEmpty(request.getIp()), DownloadLog::getIp, request.getIp())
                .like(StringUtils.isNotEmpty(request.getReferer()), DownloadLog::getReferer, request.getReferer())
                .like(StringUtils.isNotEmpty(request.getUserAgent()), DownloadLog::getUserAgent, request.getUserAgent());
        QueryDateRange.days(request.getSearchDate()).applyTo(queryWrapper, DownloadLog::getCreateTime);
        return queryWrapper;
    }


    @ApiOperationSupport(order = 20)
    @GetMapping("/storage-options")
    @ResponseBody
    @Operation(summary = "下载日志存储源筛选选项（含已删除存储源）")
    public AjaxJson<List<DownloadStorageOptionDTO>> storageOptions() {
        return AjaxJson.getSuccessData(downloadLogService.getStorageOptions());
    }


}