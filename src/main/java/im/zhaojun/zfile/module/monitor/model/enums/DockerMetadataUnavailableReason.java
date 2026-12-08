package im.zhaojun.zfile.module.monitor.model.enums;

/**
 * Docker 元数据不可用的原因，前端按原因选择提示与处理建议。
 *
 * @author zhaojun
 */
public enum DockerMetadataUnavailableReason {

    /**
     * 应用未运行在容器中，没有可查询的容器。
     */
    NOT_IN_CONTAINER,

    /**
     * 容器内没有可读的 docker.sock 或 podman.sock。
     */
    SOCKET_UNAVAILABLE,

    /**
     * 已找到 socket，但无法从 cgroup、mountinfo 或 HOSTNAME 识别当前容器 ID。
     */
    CONTAINER_ID_UNRESOLVED,

    /**
     * 调用容器引擎 API 失败、超时或响应无法解析，具体原因见 error。
     */
    QUERY_FAILED

}