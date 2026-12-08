package im.zhaojun.zfile.core.util.container;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 启动时检测容器环境并解析挂载信息，结果缓存供运行时查询；检测失败时按非容器环境处理。
 *
 * @author zhaojun
 */
@Slf4j
@Component
public class ContainerEnvDetector {

    private static final String DOCKER_ENV_FILE = "/.dockerenv";

    /**
     * Podman 标识文件路径.
     */
    private static final String CONTAINERENV_FILE = "/run/.containerenv";

    private static final String CGROUP_FILE = "/proc/1/cgroup";

    private static final String MOUNTINFO_FILE = "/proc/self/mountinfo";

    private static final String K8S_ENV = "KUBERNETES_SERVICE_HOST";

    /**
     * 需要过滤掉的文件系统类型（系统 / 虚拟 fs）.
     */
    private static final Set<String> FILTERED_FS_TYPES = Set.of(
            "overlay", "overlay2",
            "tmpfs", "proc", "sysfs",
            "cgroup", "cgroup2",
            "devpts", "mqueue", "pstore", "bpf",
            "tracefs", "debugfs", "securityfs",
            "fusectl", "configfs", "nsfs",
            "autofs", "ramfs", "binfmt_misc",
            "hugetlbfs", "devtmpfs", "rpc_pipefs", "selinuxfs",
            "fuse.lxcfs"
    );

    /**
     * 需要过滤掉的路径前缀（容器系统目录）.
     */
    private static final List<String> FILTERED_PATH_PREFIXES = List.of(
            "/proc",
            "/sys",
            "/dev",
            "/etc/hostname",
            "/etc/hosts",
            "/etc/resolv.conf",
            "/var/run",
            "/run"
    );

    /**
     * 按 {@code .../volumes/<name>/_data} 尾部识别托管卷，允许自定义运行时数据目录。
     */
    private static final Pattern VOLUME_ROOT_PATTERN = Pattern.compile(".*/volumes/([^/]+)/_data/?$");

    /**
     * 匿名卷名模式：64 位小写十六进制.
     */
    private static final Pattern ANON_VOLUME_NAME_PATTERN = Pattern.compile("^[0-9a-f]{64}$");

    private boolean inContainer;

    private String runtime = "unknown";

    private List<MountPoint> bindMounts = Collections.emptyList();

    @PostConstruct
    public void init() {
        try {
            this.runtime = detectRuntime();
            this.inContainer = !"unknown".equals(this.runtime);
            this.bindMounts = inContainer ? parseMountInfo(readMountInfo()) : Collections.emptyList();
            log.info("容器环境探测完成: inContainer={}, runtime={}, bindMounts={}",
                    inContainer, runtime, bindMounts.size());
        } catch (Exception e) {
            // 探测异常退化为非容器，避免可选能力影响应用启动
            this.inContainer = false;
            this.runtime = "unknown";
            this.bindMounts = Collections.emptyList();
            log.warn("容器环境探测失败，退化为非容器环境: {}", e.getMessage());
        }
    }

    /**
     * 是否运行在容器中.
     *
     * @return  true 表示运行在容器中
     */
    public boolean isInContainer() {
        return inContainer;
    }

    /**
     * 获取容器运行时类型.
     *
     * @return  docker / podman / kubernetes / containerd / lxc / unknown
     */
    public String getRuntime() {
        return runtime;
    }

    /**
     * 获取宿主 bind 挂载列表，按挂载点路径长度倒序（深路径优先）.
     *
     * @return  不可变挂载列表
     */
    public List<MountPoint> getBindMounts() {
        return bindMounts;
    }

    /**
     * 综合多个信号判断当前容器运行时类型.
     *
     * @return  探测出的运行时标识；未识别为容器时返回 "unknown"
     */
    private String detectRuntime() {
        // K8s 环境变量优先级最高，能直接区分编排平台
        if (System.getenv(K8S_ENV) != null) {
            return "kubernetes";
        }
        if (Files.exists(Paths.get(CONTAINERENV_FILE))) {
            return "podman";
        }
        if (Files.exists(Paths.get(DOCKER_ENV_FILE))) {
            return "docker";
        }
        // 没有标识文件时，从 cgroup 识别 containerd、lxc 等运行时。
        String cgroupRuntime = detectRuntimeByCgroup();
        if (cgroupRuntime != null) {
            return cgroupRuntime;
        }
        return "unknown";
    }

    /**
     * 通过 /proc/1/cgroup 内容判断运行时.
     *
     * @return  匹配到的运行时标识，未匹配时返回 null
     */
    private String detectRuntimeByCgroup() {
        try {
            Path path = Paths.get(CGROUP_FILE);
            if (!Files.exists(path)) {
                return null;
            }
            String content = Files.readString(path, StandardCharsets.UTF_8);
            if (content.contains("kubepods")) {
                return "kubernetes";
            }
            if (content.contains("docker")) {
                return "docker";
            }
            if (content.contains("libpod")) {
                return "podman";
            }
            if (content.contains("containerd")) {
                return "containerd";
            }
            if (content.contains("/lxc/")) {
                return "lxc";
            }
        } catch (IOException ignored) {
            // 读取失败视为未识别
        }
        return null;
    }

    /**
     * 读取 mountinfo 文件内容.
     *
     * @return  mountinfo 各行内容；文件不可读时返回空列表
     */
    private List<String> readMountInfo() {
        try {
            Path path = Paths.get(MOUNTINFO_FILE);
            if (!Files.isReadable(path)) {
                return Collections.emptyList();
            }
            return Files.readAllLines(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            log.warn("读取 mountinfo 失败: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    /**
     * 解析 mountinfo 行列表，提取宿主 bind 挂载点.
     *
     * <p>方法包级可见以便单测注入 fixture 文本。
     *
     * @param   lines
     *          mountinfo 文件内容（按行）
     * @return  过滤、去重并按路径长度倒序的挂载点列表（不可变）
     */
    List<MountPoint> parseMountInfo(List<String> lines) {
        if (lines == null || lines.isEmpty()) {
            return Collections.emptyList();
        }
        // 用 LinkedHashSet 保留首次出现顺序并去重
        Set<MountPoint> result = new LinkedHashSet<>();
        Set<String> seenPaths = new HashSet<>();
        for (String line : lines) {
            MountPoint mp = parseMountInfoLine(line);
            if (mp == null) {
                continue;
            }
            if (seenPaths.add(mp.getPath())) {
                result.add(mp);
            }
        }
        List<MountPoint> sorted = new ArrayList<>(result);
        // 按路径长度倒序，确保子路径匹配时优先命中深路径
        sorted.sort(Comparator.comparingInt((MountPoint mp) -> mp.getPath().length()).reversed());
        return Collections.unmodifiableList(sorted);
    }

    /**
     * 解析 mountinfo 行，以 {@code " - "} 分隔挂载字段和文件系统字段。
     *
     * @param   line
     *          原始行内容
     * @return  通过过滤后的 MountPoint；被过滤或解析失败时返回 null
     */
    private MountPoint parseMountInfoLine(String line) {
        if (line == null || line.isBlank()) {
            return null;
        }
        int sepIdx = line.indexOf(" - ");
        if (sepIdx < 0) {
            return null;
        }
        String head = line.substring(0, sepIdx);
        String tail = line.substring(sepIdx + 3);
        String[] headParts = head.split(" ");
        String[] tailParts = tail.split(" ");
        // head 至少需要：mountId parentId major:minor root mountPoint mountOptions
        if (headParts.length < 6 || tailParts.length < 2) {
            return null;
        }
        String mountRoot = unescapeMountPath(headParts[3]);
        String mountPoint = unescapeMountPath(headParts[4]);
        String mountOptions = headParts[5];
        String fsType = tailParts[0];

        if (mountPoint == null || mountPoint.isBlank() || "/".equals(mountPoint)) {
            return null;
        }
        if (FILTERED_FS_TYPES.contains(fsType)) {
            return null;
        }
        if (isFilteredPath(mountPoint)) {
            return null;
        }
        boolean readOnly = Arrays.asList(mountOptions.split(",")).contains("ro");
        VolumeType volumeType = resolveVolumeType(mountRoot);
        return new MountPoint(mountPoint, fsType, readOnly, mountRoot, volumeType);
    }

    /**
     * 按 mountinfo root 路径推断卷类型：命中托管卷模式后，以 64 位小写十六进制卷名识别匿名卷。
     * 其他托管卷视为命名卷，未命中模式时视为 bind 挂载。
     *
     * @param   mountRoot
     *          反转义后的 mountinfo root 字段
     * @return  卷类型，root 为空时按真实 bind 处理
     */
    private VolumeType resolveVolumeType(String mountRoot) {
        if (mountRoot == null || mountRoot.isBlank()) {
            return VolumeType.BIND;
        }
        Matcher matcher = VOLUME_ROOT_PATTERN.matcher(mountRoot);
        if (!matcher.matches()) {
            return VolumeType.BIND;
        }
        String volumeName = matcher.group(1);
        return ANON_VOLUME_NAME_PATTERN.matcher(volumeName).matches()
                ? VolumeType.ANON_VOLUME
                : VolumeType.NAMED_VOLUME;
    }

    /**
     * 判断路径是否属于需要过滤的容器系统路径.
     *
     * @param   path
     *          挂载点路径
     * @return  true 表示属于系统路径需要过滤
     */
    private boolean isFilteredPath(String path) {
        for (String prefix : FILTERED_PATH_PREFIXES) {
            if (path.equals(prefix) || path.startsWith(prefix + "/")) {
                return true;
            }
        }
        return false;
    }

    /**
     * 反转义 mountinfo 中的特殊字符（空格 \040、制表符 \011 等）.
     *
     * @param   raw
     *          原始字段值
     * @return  反转义后的字符串
     */
    private String unescapeMountPath(String raw) {
        if (raw == null || raw.indexOf('\\') < 0) {
            return raw;
        }
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '\\' && i + 3 < raw.length()) {
                String oct = raw.substring(i + 1, i + 4);
                try {
                    sb.append((char) Integer.parseInt(oct, 8));
                    i += 3;
                    continue;
                } catch (NumberFormatException ignored) {
                    // 非法八进制保留原字符
                }
            }
            sb.append(c);
        }
        return sb.toString();
    }

}