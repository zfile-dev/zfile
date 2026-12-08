package im.zhaojun.zfile.module.monitor.model.result;

import im.zhaojun.zfile.module.monitor.model.enums.DockerMetadataUnavailableReason;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Collections;
import java.util.List;

@Data
@NoArgsConstructor
@Schema(description = "Docker 容器元数据")
public class DockerMetadataResult {

    @Schema(description = "Docker 元数据是否可用")
    private Boolean available;

    @Schema(description = "实际探测到的 docker.sock 路径，未挂载时为 null")
    private String socketPath;

    @Schema(description = "容器 ID（12 字符或 64 字符 hex），未识别时为 null")
    private String containerId;

    @Schema(description = "镜像名（来自 Config.Image，含 tag 或 digest）")
    private String image;

    @Schema(description = "容器名（已去掉前导 / 字符）")
    private String containerName;

    @Schema(description = "创建时间，ISO-8601 字符串")
    private String created;

    @Schema(description = "启动时间，ISO-8601 字符串")
    private String startedAt;

    @Schema(description = "容器状态，如 running / exited / paused")
    private String status;

    @Schema(description = "是否在运行")
    private Boolean running;

    @Schema(description = "健康检查状态，若 Dockerfile 没有 HEALTHCHECK 则为 null")
    private String healthStatus;

    @Schema(description = "重启策略名，如 no / on-failure / unless-stopped / always")
    private String restartPolicy;

    @Schema(description = "挂载点列表")
    private List<DockerMountInfo> mounts;

    @Schema(description = "元数据不可用的原因，可用时为 null")
    private DockerMetadataUnavailableReason unavailableReason;

    @Schema(description = "错误摘要，正常时为 null")
    private String error;

    @Schema(description = "运维提示，如未挂载 sock 时提示如何挂载，正常时为 null")
    private String hint;

    /**
     * 构造一个 available=false 的结果，常用于 sock 未挂载或 containerId 识别失败的场景.
     *
     * @param   reason
     *          不可用原因
     * @param   error
     *          错误摘要，可为 null
     * @param   hint
     *          运维提示，可为 null
     * @return  available 为 false 的结果对象
     */
    public static DockerMetadataResult unavailable(DockerMetadataUnavailableReason reason, String error, String hint) {
        DockerMetadataResult r = new DockerMetadataResult();
        r.available = false;
        r.unavailableReason = reason;
        r.error = error;
        r.hint = hint;
        r.mounts = Collections.emptyList();
        return r;
    }

}