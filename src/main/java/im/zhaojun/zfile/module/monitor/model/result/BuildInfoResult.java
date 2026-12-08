package im.zhaojun.zfile.module.monitor.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 后端构建信息；无法获取的字段为 unknown。
 *
 * @author zhaojun
 */
@Data
@Schema(description = "后端构建信息")
public class BuildInfoResult {

    @Schema(description = "后端版本号", example = "4.5.0")
    private String version;

    @Schema(description = "git 短提交号", example = "6513a25b")
    private String gitCommitId;

    @Schema(description = "git 提交时间（Asia/Shanghai）", example = "2026-05-17 21:00:00")
    private String gitCommitTime;

    @Schema(description = "构建时间（Asia/Shanghai）", example = "2026-05-17 21:30:00")
    private String buildTime;

}