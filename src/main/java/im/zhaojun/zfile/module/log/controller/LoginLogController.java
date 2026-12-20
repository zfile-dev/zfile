package im.zhaojun.zfile.module.log.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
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
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.link.model.request.BatchDeleteRequest;
import im.zhaojun.zfile.module.link.model.request.QueryLoginLogRequest;
import im.zhaojun.zfile.module.log.model.entity.LoginLog;
import im.zhaojun.zfile.module.log.model.request.UpdateLoginLogConfigRequest;
import im.zhaojun.zfile.module.log.model.result.LoginLogConfigResult;
import im.zhaojun.zfile.module.log.service.LoginLogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import java.util.List;

/**
 * 用户登录日志接口
 *
 * @author zhaojun
 */
@Tag(name = "登录日志管理")
@ApiSort(7)
@Controller
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin/login/log")
public class LoginLogController {

    private final LoginLogService loginLogService;

    private final SystemConfigService systemConfigService;

    public LoginLogController(LoginLogService loginLogService, SystemConfigService systemConfigService) {
        this.loginLogService = loginLogService;
        this.systemConfigService = systemConfigService;
    }

    @ApiOperationSupport(order = 1)
    @GetMapping("/config")
    @Operation(summary = "获取登录日志配置")
    @ResponseBody
    public AjaxJson<LoginLogConfigResult> getConfig() {
        LoginLogConfigResult result = new LoginLogConfigResult();
        result.setLoginLogMode(systemConfigService.getSystemConfig().getLoginLogMode());
        return AjaxJson.getSuccessData(result);
    }

    @ApiOperationSupport(order = 2)
    @PutMapping("/config")
    @Operation(summary = "更新登录日志配置")
    @DemoDisable
    @ResponseBody
    public AjaxJson<Void> updateConfig(@Valid @RequestBody UpdateLoginLogConfigRequest request) {
        SystemConfigDTO update = new SystemConfigDTO();
        update.setLoginLogMode(request.getLoginLogMode());
        systemConfigService.updateSystemConfig(update);
        return AjaxJson.getSuccess();
    }

    @ApiOperationSupport(order = 3)
    @GetMapping("/list")
    @Operation(summary = "登录日志列表")
    @ResponseBody
    public AjaxJson<List<LoginLog>> list(@ModelAttribute QueryLoginLogRequest queryLoginLogRequest) {
        queryLoginLogRequest.validatePagination(PaginationRequest.ADMIN_MAX_LIMIT);
        Page<LoginLog> pages = new Page<LoginLog>(queryLoginLogRequest.getPage(), queryLoginLogRequest.getLimit())
                .addOrder(OrderItem.desc("create_time"), OrderItem.desc("id"));

        LambdaQueryWrapper<LoginLog> queryWrapper = buildQueryWrapper(queryLoginLogRequest);

        Page<LoginLog> selectResult = loginLogService.selectPage(pages, queryWrapper);
        return AjaxJson.getPageData(selectResult.getTotal(), selectResult.getRecords());
    }

    /**
     * 删除指定登录日志.
     *
     * @param   id
     *          登录日志 ID
     * @return  删除结果
     */
    @ApiOperationSupport(order = 4)
    @DeleteMapping("/delete/{id}")
    @Operation(summary = "删除登录日志")
    @DemoDisable
    @ResponseBody
    public AjaxJson<Void> deleteById(@PathVariable Integer id) {
        loginLogService.removeById(id);
        return AjaxJson.getSuccess();
    }

    /**
     * 批量删除选中的登录日志.
     *
     * @param   batchDeleteRequest
     *          登录日志 ID 集合
     * @return  删除结果
     */
    @ApiOperationSupport(order = 5)
    @PostMapping("/delete/batch")
    @Operation(summary = "批量删除登录日志")
    @DemoDisable
    @ResponseBody
    public AjaxJson<Void> batchDelete(@Valid @RequestBody BatchDeleteRequest batchDeleteRequest) {
        loginLogService.removeBatchByIds(batchDeleteRequest.getIds());
        return AjaxJson.getSuccess();
    }

    /**
     * 删除当前查询条件下的全部登录日志.
     *
     * @param   queryLoginLogRequest
     *          登录日志查询条件
     * @param   confirmAll
     *          是否明确确认删除全部日志
     * @return  删除结果
     */
    @ApiOperationSupport(order = 6)
    @PostMapping("/delete/batch/query")
    @Operation(summary = "根据查询条件批量删除登录日志")
    @DemoDisable
    @ResponseBody
    public AjaxJson<Void> batchDeleteBySearchParams(
            @RequestBody QueryLoginLogRequest queryLoginLogRequest,
            @RequestParam(defaultValue = "false") boolean confirmAll) {
        LambdaQueryWrapper<LoginLog> query = buildQueryWrapper(queryLoginLogRequest);
        if (query.isEmptyOfNormal() != confirmAll) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "请核对筛选条件，删除全部日志需要明确确认");
        }
        loginLogService.deleteByQueryWrapper(query);
        return AjaxJson.getSuccess();
    }

    /**
     * 构建登录日志查询条件，保证列表查询与按条件删除使用相同筛选语义.
     *
     * @param   request
     *          登录日志查询参数
     * @return  登录日志查询条件
     */
    private LambdaQueryWrapper<LoginLog> buildQueryWrapper(QueryLoginLogRequest request) {
        LambdaQueryWrapper<LoginLog> queryWrapper = new LambdaQueryWrapper<LoginLog>()
                .like(StringUtils.isNotEmpty(request.getUsername()), LoginLog::getUsername, request.getUsername())
                .like(StringUtils.isNotEmpty(request.getPassword()), LoginLog::getPassword, request.getPassword())
                .like(StringUtils.isNotEmpty(request.getIp()), LoginLog::getIp, request.getIp())
                .like(StringUtils.isNotEmpty(request.getUserAgent()), LoginLog::getUserAgent, request.getUserAgent())
                .like(StringUtils.isNotEmpty(request.getReferer()), LoginLog::getReferer, request.getReferer())
                .like(StringUtils.isNotEmpty(request.getResult()), LoginLog::getResult, request.getResult());
        QueryDateRange.days(request.getSearchDate()).applyTo(queryWrapper, LoginLog::getCreateTime);
        return queryWrapper;
    }

}