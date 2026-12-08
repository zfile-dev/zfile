package im.zhaojun.zfile.module.monitor.probe;

import cn.hutool.core.exceptions.ExceptionUtil;
import cn.hutool.core.util.StrUtil;
import tools.jackson.databind.JsonNode;
import im.zhaojun.zfile.core.util.container.ContainerEnvDetector;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.monitor.model.enums.DockerMetadataUnavailableReason;
import im.zhaojun.zfile.module.monitor.model.result.DockerMetadataResult;
import im.zhaojun.zfile.module.monitor.model.result.DockerMountInfo;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 只读查询当前 Docker 或 Podman 容器的元数据，不提供容器管理操作。
 *
 * @author zhaojun
 */
@Slf4j
@Component
public class DockerMetadataProbe {

    /**
     * 候选 socket 路径（按优先级）：Docker 标准路径与 Podman docker-compat 路径.
     */
    static final List<Path> CANDIDATE_SOCKETS = List.of(
            Paths.get("/var/run/docker.sock"),
            Paths.get("/run/podman/podman.sock")
    );

    /**
     * 容器 id 匹配：Docker / containerd / podman cgroup 行中 64-hex id 段.
     */
    private static final Pattern CGROUP_ID_PATTERN = Pattern.compile(
            "(?:^|/)(?:docker[-/]|containerd[-/]|crio-|libpod-)([0-9a-f]{12,64})"
    );

    /**
     * 从 mountinfo 的 {@code /containers/<id>/} 路径提取容器 ID。
     */
    private static final Pattern MOUNTINFO_ID_PATTERN = Pattern.compile("/containers/([0-9a-f]{64})/");

    /**
     * 未设置自定义主机名时，从 12 位十六进制 HOSTNAME 提取容器 ID。
     */
    private static final Pattern HOSTNAME_ID_PATTERN = Pattern.compile("^[0-9a-f]{12}$");

    /**
     * UDS 请求超时.
     */
    private static final Duration UDS_TIMEOUT = Duration.ofMillis(2000);

    private final ContainerEnvDetector containerEnvDetector;

    /**
     * 启动期探测到的可用 socket，null 表示不可用.
     */
    private Path activeSocket;

    /**
     * 启动期检测的容器 id（短或长 hex），null 表示未识别.
     */
    private String containerId;

    public DockerMetadataProbe(ContainerEnvDetector containerEnvDetector) {
        this.containerEnvDetector = containerEnvDetector;
    }

    /**
     * 启动期一次性探测：docker.sock 是否可用 + 自身 container id 解析.
     */
    @PostConstruct
    public void init() {
        if (!containerEnvDetector.isInContainer()) {
            log.info("Docker 元数据探针: 未运行在容器中，跳过 docker.sock 探测");
            return;
        }
        try {
            this.activeSocket = pickReadableSocket();
            this.containerId = detectContainerId();
            if (this.activeSocket != null && this.containerId != null) {
                log.info("Docker 元数据探针初始化完成: socket={}, containerId={}",
                        this.activeSocket, abbreviate(this.containerId));
            } else if (this.activeSocket != null) {
                log.warn("Docker 元数据探针: socket={} 可用但无法解析自身 container id", this.activeSocket);
            } else {
                // 仅在启动期探测时输出一次 WARN，运行时调用不再重复告警
                log.warn("Docker 元数据探针: 未发现可读的 docker.sock，相关元数据不可见");
            }
        } catch (Exception e) {
            this.activeSocket = null;
            this.containerId = null;
            log.warn("Docker 元数据探针初始化失败，退化为不可用: {}", e.getMessage());
        }
    }

    /**
     * 执行一次元数据探测，失败时返回 available=false 而不抛异常.
     *
     * @return  元数据结果
     */
    public DockerMetadataResult probe() {
        if (!containerEnvDetector.isInContainer()) {
            return DockerMetadataResult.unavailable(DockerMetadataUnavailableReason.NOT_IN_CONTAINER,
                    "未运行在容器中", null);
        }
        if (activeSocket == null) {
            return DockerMetadataResult.unavailable(DockerMetadataUnavailableReason.SOCKET_UNAVAILABLE,
                    "未挂载 docker.sock",
                    "未挂载 docker.sock，无法获取容器元数据。请按你的部署方式（docker run / docker compose）挂载只读 docker.sock 后重建容器"
            );
        }
        if (containerId == null) {
            return DockerMetadataResult.unavailable(DockerMetadataUnavailableReason.CONTAINER_ID_UNRESOLVED,
                    "无法解析当前容器 id",
                    "已找到 docker.sock，但无法解析当前容器 id（cgroup / mountinfo / HOSTNAME 均失败）"
            );
        }
        return doInspect(activeSocket, containerId);
    }

    /**
     * 调用 docker.sock {@code GET /containers/{id}/json} 并解析为 DTO.
     *
     * @param   socket
     *          活跃 socket 路径
     * @param   cid
     *          容器 id（短或长 hex）
     * @return  解析结果
     */
    private DockerMetadataResult doInspect(Path socket, String cid) {
        DockerMetadataResult result = new DockerMetadataResult();
        result.setSocketPath(socket.toString());
        result.setContainerId(cid);
        DockerUdsClient client = new DockerUdsClient(socket, UDS_TIMEOUT);
        try {
            DockerUdsClient.HttpResponse resp = client.get("/containers/" + cid + "/json");
            if (resp.status() != 200) {
                result.setAvailable(false);
                result.setUnavailableReason(DockerMetadataUnavailableReason.QUERY_FAILED);
                result.setError("docker API 返回 " + resp.status() + " " + resp.reason());
                result.setMounts(List.of());
                return result;
            }
            JsonNode root = JsonUtil.parseNode(resp.body());
            if (root == null || !root.isObject()) {
                result.setAvailable(false);
                result.setUnavailableReason(DockerMetadataUnavailableReason.QUERY_FAILED);
                result.setError("docker API 响应解析失败");
                result.setMounts(List.of());
                return result;
            }
            fillFromInspectJson(result, root);
            result.setAvailable(true);
            return result;
        } catch (IOException e) {
            log.warn("Docker API 调用失败: socket={}, containerId={}, err={}",
                    socket, abbreviate(cid), e.getMessage());
            result.setAvailable(false);
            result.setUnavailableReason(DockerMetadataUnavailableReason.QUERY_FAILED);
            result.setError(rootMessage(e));
            result.setMounts(List.of());
            return result;
        } catch (Exception e) {
            log.warn("Docker 元数据解析失败: socket={}, containerId={}, err={}",
                    socket, abbreviate(cid), e.getMessage(), e);
            result.setAvailable(false);
            result.setUnavailableReason(DockerMetadataUnavailableReason.QUERY_FAILED);
            result.setError(rootMessage(e));
            result.setMounts(List.of());
            return result;
        }
    }

    /**
     * 把 Engine API JSON 字段映射到 DTO.
     *
     * @param   result
     *          DTO 目标
     * @param   root
     *          根 JsonNode
     */
    private static void fillFromInspectJson(DockerMetadataResult result, JsonNode root) {
        // 容器名：Docker 返回 "/name"，Podman 不带 /；统一 strip
        String name = textOrNull(root, "Name");
        if (name != null && name.startsWith("/")) {
            name = name.substring(1);
        }
        result.setContainerName(name);
        result.setCreated(textOrNull(root, "Created"));

        JsonNode config = root.path("Config");
        result.setImage(textOrNull(config, "Image"));

        JsonNode state = root.path("State");
        if (!state.isMissingNode()) {
            result.setStatus(textOrNull(state, "Status"));
            result.setRunning(state.path("Running").asBoolean(false));
            result.setStartedAt(textOrNull(state, "StartedAt"));
            JsonNode health = state.path("Health");
            if (!health.isMissingNode() && !health.isNull()) {
                result.setHealthStatus(textOrNull(health, "Status"));
            }
        }

        JsonNode hostConfig = root.path("HostConfig");
        if (!hostConfig.isMissingNode()) {
            JsonNode restartPolicy = hostConfig.path("RestartPolicy");
            if (!restartPolicy.isMissingNode()) {
                result.setRestartPolicy(textOrNull(restartPolicy, "Name"));
            }
        }

        // Mounts 数组：Source / Destination / Type / Mode / RW 透传
        List<DockerMountInfo> mounts = new ArrayList<>();
        JsonNode mountsNode = root.path("Mounts");
        if (mountsNode.isArray()) {
            for (JsonNode m : mountsNode) {
                DockerMountInfo info = new DockerMountInfo();
                info.setType(textOrNull(m, "Type"));
                info.setSource(textOrNull(m, "Source"));
                info.setDestination(textOrNull(m, "Destination"));
                info.setMode(textOrNull(m, "Mode"));
                info.setReadWrite(m.has("RW") ? m.get("RW").asBoolean(false) : null);
                mounts.add(info);
            }
        }
        result.setMounts(mounts);
    }

    private static String textOrNull(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return null;
        }
        String v = node.get(field).asText(null);
        if (v == null || v.isEmpty()) {
            return null;
        }
        return v;
    }

    /**
     * 在候选 sock 列表中挑选第一个可读路径.
     *
     * @return  可读 sock 路径，全部不可用时返回 null
     */
    static Path pickReadableSocket() {
        return pickReadableSocket(CANDIDATE_SOCKETS);
    }

    static Path pickReadableSocket(List<Path> candidates) {
        for (Path p : candidates) {
            try {
                if (Files.exists(p) && Files.isReadable(p)) {
                    return p;
                }
            } catch (SecurityException ignored) {
                // SecurityManager 限制读权限：视为不可用
            }
        }
        return null;
    }

    /**
     * 三级回退检测容器 id：cgroup -> mountinfo -> HOSTNAME.
     *
     * @return  容器 id（短或长 hex），未识别时返回 null
     */
    static String detectContainerId() {
        return detectContainerId(Paths.get("/proc/self/cgroup"), Paths.get("/proc/self/mountinfo"),
                System.getenv("HOSTNAME"));
    }

    static String detectContainerId(Path cgroupFile, Path mountinfoFile, String hostname) {
        // 1. cgroup（cgroup v1 上稳定；v2 经常只剩 "0::/"）
        try {
            Path p = cgroupFile;
            if (Files.isReadable(p)) {
                String content = Files.readString(p, StandardCharsets.UTF_8);
                Matcher m = CGROUP_ID_PATTERN.matcher(content);
                if (m.find()) {
                    return m.group(1);
                }
            }
        } catch (IOException ignored) {
            // 读不到视为未匹配
        }

        // cgroup 未提供 ID 时尝试 mountinfo。
        try {
            Path p = mountinfoFile;
            if (Files.isReadable(p)) {
                for (String line : Files.readAllLines(p, StandardCharsets.UTF_8)) {
                    Matcher m = MOUNTINFO_ID_PATTERN.matcher(line);
                    if (m.find()) {
                        return m.group(1);
                    }
                }
            }
        } catch (IOException ignored) {
            // 读不到视为未匹配
        }

        // 最后尝试默认格式的 HOSTNAME。
        if (hostname != null && HOSTNAME_ID_PATTERN.matcher(hostname).matches()) {
            return hostname;
        }
        return null;
    }

    private static String rootMessage(Throwable t) {
        return StrUtil.maxLength(ExceptionUtil.getRootCauseMessage(t), 200);
    }

    private static String abbreviate(String id) {
        if (id == null) {
            return null;
        }
        return id.length() > 12 ? id.substring(0, 12) : id;
    }

}