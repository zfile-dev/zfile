package im.zhaojun.zfile.core.util.container;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * 挂载表行，可表示真实挂载或未匹配挂载的关键路径。
 *
 * @author zhaojun
 */
@Data
@Schema(description = "统一挂载表行")
public class UnifiedMountRow {

    @Schema(description = "容器内路径", example = "/root/.zfile-v4/db")
    private String containerPath;

    /**
     * 宿主源路径（mountinfo root 字段）；虚拟行为空.
     */
    @Schema(description = "宿主源路径（mountinfo root 字段），虚拟行为空",
            example = "/var/lib/docker/volumes/<id>/_data")
    private String hostPath;

    /**
     * 卷类型名：BIND / ANON_VOLUME / NAMED_VOLUME；虚拟行为空.
     */
    @Schema(description = "卷类型：BIND 真实 bind / ANON_VOLUME 匿名卷 / NAMED_VOLUME 命名卷，虚拟行为空",
            example = "ANON_VOLUME")
    private String volumeType;

    /**
     * 文件系统类型，如 ext4 / xfs / fuse；虚拟行为空.
     */
    @Schema(description = "文件系统类型，虚拟行为空", example = "ext4")
    private String fsType;

    /**
     * 是否只读；虚拟行为空.
     */
    @Schema(description = "是否只读，虚拟行为空", example = "false")
    private Boolean readOnly;

    /**
     * 修复建议（如建议的 -v 参数片段），可空；多关键路径命中时去重合并为多行.
     */
    @Schema(description = "修复建议（可空），多关键路径命中时去重合并为多行")
    private String suggestion;

    /**
     * 是否为虚拟行：true 表示无对应真实 bind 挂载，仅由关键路径检查推导.
     */
    @Schema(description = "是否为虚拟行：true 表示无对应真实 bind 挂载，仅由关键路径检查推导",
            example = "false")
    private boolean virtual;

    /**
     * 命中的关键路径标签列表，未命中时为空列表.
     */
    @Schema(description = "命中的关键路径标签列表，未命中时为空列表")
    private List<CriticalTag> criticalTags;

}