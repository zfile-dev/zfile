package im.zhaojun.zfile.module.dashboard.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
@Schema(description = "管理后台仪表盘资源计数概览结果")
public class DashboardOverviewResult {

    @Schema(description = "存储源总数")
    private Long storageCount;

    @Schema(description = "用户总数")
    private Long userCount;

    @Schema(description = "分享总数")
    private Long shareCount;

    @Schema(description = "短链总数")
    private Long shortLinkCount;

}