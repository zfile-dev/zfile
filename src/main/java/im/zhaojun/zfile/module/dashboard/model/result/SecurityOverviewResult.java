package im.zhaojun.zfile.module.dashboard.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.Date;
import java.util.List;

@Data
@Schema(description = "管理后台仪表盘安全概览结果")
public class SecurityOverviewResult {

    @Schema(description = "今日登录成功数")
    private Long todayLoginCount;

    @Schema(description = "今日登录失败数")
    private Long todayLoginFailCount;

    @Schema(description = "最近登录记录列表（默认最近 5 条，按时间倒序）")
    private List<RecentLoginItem> recentLogins;

    /**
     * 最近登录记录项.
     *
     * @author zhaojun
     */
    @Data
    @Schema(description = "最近登录记录项")
    public static class RecentLoginItem {

        @Schema(description = "登录用户名，可能为空")
        private String username;

        @Schema(description = "登录 IP，可能为空")
        private String ip;

        @Schema(description = "登录 User-Agent，可能为空")
        private String userAgent;

        @Schema(description = "登录时间")
        private Date loginTime;

        @Schema(description = "是否登录成功")
        private Boolean success;

    }

}