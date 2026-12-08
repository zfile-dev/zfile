package im.zhaojun.zfile.module.update.model;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "更新检测结果")
public class UpdateCheckResult {

    @Schema(description = "是否发现新版本")
    private boolean updateAvailable;

    @Schema(description = "当前版本能否参与语义版本比较")
    private boolean versionComparable;

    @Schema(description = "当前运行版本是否高于文档站公开版本")
    private boolean currentVersionAhead;

    @Schema(description = "当前运行版本", example = "5.0.0")
    private String currentVersion;

    @Schema(description = "文档站发布的最新版本", example = "5.0.1")
    private String latestVersion;

    @Schema(description = "发布日期", example = "2026-07-13")
    private String releaseDate;

    @Schema(description = "更新标题")
    private String title;

    @Schema(description = "更新摘要")
    private String summary;

    @Schema(description = "完整更新日志地址")
    private String changelogUrl;

    @Schema(description = "升级说明地址")
    private String downloadUrl;

    @Schema(description = "结构化更新内容")
    private List<UpdateSection> sections = new ArrayList<>();

}