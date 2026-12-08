package im.zhaojun.zfile.module.dashboard.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * 仪表盘指标明细。趋势为含今天的连续 14 天，按日期升序；无数据日期的 count 为 0。
 *
 * @author zhaojun
 */
@Data
@Schema(description = "管理后台仪表盘 KPI 明细聚合结果")
public class DashboardKpiDetailResult {

    @Schema(description = "启用的存储源数")
    private Long storageEnabledCount;

    @Schema(description = "禁用的存储源数")
    private Long storageDisabledCount;

    @Schema(description = "近 7 天新增用户数")
    private Long userWeeklyNewCount;

    @Schema(description = "近 14 天每天新增用户数（补齐 14 天，按日期升序）")
    private List<DashboardTrendItem> userTrend;

    @Schema(description = "有效分享数（未设置过期时间或过期时间晚于当前）")
    private Long shareValidCount;

    @Schema(description = "近 14 天每天新增分享数（补齐 14 天，按日期升序）")
    private List<DashboardTrendItem> shareTrend;

    @Schema(description = "今日新增短链数")
    private Long shortTodayNewCount;

    @Schema(description = "近 14 天每天新增短链数（补齐 14 天，按日期升序）")
    private List<DashboardTrendItem> shortTrend;

}