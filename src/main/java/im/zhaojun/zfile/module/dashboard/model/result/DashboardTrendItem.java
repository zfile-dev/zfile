package im.zhaojun.zfile.module.dashboard.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 仪表盘 KPI 趋势单日数据项.
 *
 * <p>用于 KPI 卡片的 sparkline，每项表示某一天的新增数量。
 *
 * @author zhaojun
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "仪表盘 KPI 趋势单日数据项")
public class DashboardTrendItem {

    @Schema(description = "日期，格式 yyyy-MM-dd", example = "2026-06-24")
    private String date;

    @Schema(description = "当日新增数量")
    private Long count;

}