package im.zhaojun.zfile.module.system.model.result;

import im.zhaojun.zfile.core.util.container.UnifiedMountRow;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

@Data
@Schema(description = "运行时环境探测结果")
public class RuntimeEnvResult {

    @Schema(description = "是否运行在容器中")
    private boolean inContainer;

    @Schema(description = "容器运行时类型", example = "docker")
    private String runtime;

    @Schema(description = "当前数据库类型（产品名，如 SQLite / MySQL）；获取失败时为 null", example = "SQLite")
    private String dbType;

    @Schema(description = "宿主 bind 挂载列表（容器视角）")
    private List<MountItem> bindMounts;

    @Schema(description = "关键路径检查结果列表")
    private List<CriticalPathItem> criticalPaths;

    @Schema(description = "统一挂载表：bind 挂载与关键路径检查结果合并后的行列表")
    private List<UnifiedMountRow> unifiedMountRows;

    /**
     * bind 挂载点条目.
     */
    @Data
    @Schema(description = "宿主 bind 挂载点信息")
    public static class MountItem {

        @Schema(description = "挂载点路径（容器视角）", example = "/root/.zfile-v4/db")
        private String path;

        @Schema(description = "文件系统类型", example = "ext4")
        private String fsType;

        @Schema(description = "是否只读", example = "false")
        private boolean readOnly;

        @Schema(description = "卷类型：BIND 真实 bind / ANON_VOLUME 匿名卷 / NAMED_VOLUME 命名卷",
                example = "ANON_VOLUME")
        private String volumeType;

        @Schema(description = "宿主源路径（mountinfo root 字段）；单盘部署即宿主完整路径，"
                + "多盘 / 独立分区 / NAS 为相对该存储的子树路径",
                example = "/var/lib/docker/volumes/<id>/_data")
        private String hostPath;

    }

    /**
     * 关键路径检查条目.
     */
    @Data
    @Schema(description = "关键路径检查结果")
    public static class CriticalPathItem {

        @Schema(description = "路径标识 key", example = "db")
        private String key;

        @Schema(description = "中文展示名", example = "数据库目录")
        private String displayName;

        @Schema(description = "容器内路径", example = "/root/.zfile-v4/db")
        private String containerPath;

        @Schema(description = "挂载状态", example = "MOUNTED")
        private String status;

        @Schema(description = "严重级别", example = "HIGH")
        private String severity;

        @Schema(description = "修复建议（可空）")
        private String suggestion;

        @Schema(description = "目录占用大小（字节）；仅 db / log 目录计算，路径不存在或不可读时为 null",
                example = "10485760")
        private Long sizeBytes;

        @Schema(description = "目录占用大小（可读格式）；与 sizeBytes 同步，为 null 时表示未计算或不可读",
                example = "10 MB")
        private String sizeReadable;

    }

}