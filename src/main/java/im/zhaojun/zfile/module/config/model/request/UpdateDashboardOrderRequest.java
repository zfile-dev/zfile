package im.zhaojun.zfile.module.config.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 仪表盘区块排序请求。区块 ID 由前端定义，前端读取时会忽略未知 ID 并补齐缺失区块，后端按原样保存。
 *
 * @author zhaojun
 */
@Data
@Schema(description = "仪表盘区块排序请求参数类")
public class UpdateDashboardOrderRequest {

    @Schema(title = "仪表盘区块排序", description = "管理后台仪表盘各区块的显示顺序（全局共享一套）", example = "[\"kpi\",\"monitor\",\"security\",\"mounts\",\"system\"]")
    @NotNull(message = "仪表盘区块排序不能为空")
    private List<String> dashboardSectionOrder;

}