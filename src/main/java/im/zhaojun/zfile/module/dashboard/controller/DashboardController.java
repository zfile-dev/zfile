package im.zhaojun.zfile.module.dashboard.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.dashboard.model.result.DashboardKpiDetailResult;
import im.zhaojun.zfile.module.dashboard.model.result.DashboardOverviewResult;
import im.zhaojun.zfile.module.dashboard.model.result.SecurityOverviewResult;
import im.zhaojun.zfile.module.dashboard.service.DashboardSecurityQueryService;
import im.zhaojun.zfile.module.dashboard.service.DashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * @author zhaojun
 */
@Tag(name = "管理后台仪表盘")
@RestController
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin/dashboard")
public class DashboardController {

    @Resource
    private DashboardService dashboardService;

    @Resource
    private DashboardSecurityQueryService dashboardSecurityQueryService;

    @Operation(summary = "仪表盘资源计数概览", description = "返回存储源、用户、分享、短链的总数")
    @GetMapping("/overview")
    public AjaxJson<DashboardOverviewResult> overview() {
        return AjaxJson.getSuccessData(dashboardService.getOverview());
    }

    @Operation(summary = "仪表盘 KPI 明细聚合",
            description = "返回 KPI 卡片副标数据（启用 / 禁用存储源、近 7 天新增用户、有效分享、" +
                    "今日新增短链）与近 14 天每日新增的 sparkline 趋势（补齐 14 天，按日期升序）")
    @GetMapping("/kpi-detail")
    public AjaxJson<DashboardKpiDetailResult> kpiDetail() {
        return AjaxJson.getSuccessData(dashboardService.getKpiDetail());
    }

    @Operation(summary = "仪表盘安全概览",
            description = "返回在线会话数、今日登录成功 / 失败数、今日审计事件总数与最近登录记录；")
    @GetMapping("/security-overview")
    public AjaxJson<SecurityOverviewResult> securityOverview() {
        return AjaxJson.getSuccessData(dashboardSecurityQueryService.getSecurityOverview());
    }

}