package im.zhaojun.zfile.core.util.container;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 关键路径的挂载标签。
 *
 * @author zhaojun
 */
@Data
@Schema(description = "关键路径标签")
public class CriticalTag {

    @Schema(description = "关键路径标识 key，如 db / log / config", example = "db")
    private String key;

    @Schema(description = "中文展示名", example = "数据库目录")
    private String displayName;

    /**
     * 关键路径的容器内路径，外部数据库等场景可为空.
     */
    @Schema(description = "关键路径容器内路径（可空）", example = "/root/.zfile-v4/db")
    private String containerPath;

    /**
     * 挂载状态名，取值见 {@link MountStatus}.
     */
    @Schema(description = "挂载状态", example = "MOUNTED")
    private String status;

    /**
     * 严重级别名，取值见 {@code PathSeverity}.
     */
    @Schema(description = "严重级别", example = "HIGH")
    private String severity;

}