package im.zhaojun.zfile.module.monitor.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Docker 容器挂载点信息（来自 Engine API {@code Mounts[]}）.
 *
 * @author zhaojun
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Docker 容器挂载点信息")
public class DockerMountInfo {

    @Schema(description = "挂载类型，如 bind / volume / tmpfs")
    private String type;

    @Schema(description = "宿主侧路径或卷的实际宿主位置")
    private String source;

    @Schema(description = "容器内挂载路径")
    private String destination;

    @Schema(description = "挂载模式，如 rw / ro / rw,z")
    private String mode;

    @Schema(description = "是否可读写")
    private Boolean readWrite;

}