package im.zhaojun.zfile.core.util.container;

import im.zhaojun.zfile.core.config.datasource.DatabaseType;
import im.zhaojun.zfile.core.util.StringUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 按当前系统配置检查关键路径的挂载状态及风险，每次调用重新读取配置。
 *
 * @author zhaojun
 */
@Slf4j
@Component
public class CriticalPathInspector {

    private static final String CONF_DATASOURCE_URL = "spring.datasource.url";

    /**
     * SQLite 数据库文件路径配置 key（zfile 自定义，与 datasource 解耦）.
     *
     * <p>默认 {@code ${user.home}/.zfile-v4/db/zfile}（指向文件）；切换外部数据库后该默认值仍在，
     * 取其父目录即容器内 db 目录，用于在外部 DB 场景识别镜像 VOLUME 自动建的匿名卷归属。
     */
    private static final String CONF_DB_PATH = "zfile.db.path";

    /**
     * 日志路径配置 key（zfile 自定义）.
     */
    private static final String CONF_LOG_PATH = "zfile.log.path";

    /**
     * 日志文件配置 key（Spring Boot 标准）.
     */
    private static final String CONF_LOGGING_FILE_NAME = "logging.file.name";

    /**
     * 日志路径配置 key（Spring Boot 标准）.
     */
    private static final String CONF_LOGGING_FILE_PATH = "logging.file.path";

    /**
     * 外置配置文件相关 key.
     */
    private static final String[] CONF_CONFIG_LOCATIONS = new String[]{
            "spring.config.location",
            "spring.config.import",
            "spring.config.additional-location"
    };

    private final ContainerEnvDetector containerEnvDetector;

    private final Environment environment;

    private final ObjectProvider<CriticalPathContributor> criticalPathContributors;

    public CriticalPathInspector(ContainerEnvDetector containerEnvDetector, Environment environment,
                                 ObjectProvider<CriticalPathContributor> criticalPathContributors) {
        this.containerEnvDetector = containerEnvDetector;
        this.environment = environment;
        this.criticalPathContributors = criticalPathContributors;
    }

    /**
     * 执行关键路径检查.
     *
     * @return  关键路径检查结果列表，依次为 DB / 日志 / 配置文件，之后是业务模块追加的目录
     */
    public List<CriticalPath> inspect() {
        boolean inContainer = containerEnvDetector.isInContainer();
        List<MountPoint> mounts = containerEnvDetector.getBindMounts();

        List<CriticalPath> result = new ArrayList<>(3);
        result.add(inspectDb(inContainer, mounts));
        result.add(inspectLog(inContainer, mounts));
        result.add(inspectConfigFile(inContainer, mounts));
        criticalPathContributors.orderedStream()
                .map(CriticalPathContributor::candidate)
                .filter(Objects::nonNull)
                .forEach(candidate -> result.add(inspectDirectory(candidate, inContainer, mounts)));
        return Collections.unmodifiableList(result);
    }

    /**
     * 检查指定目录的挂载状态。
     *
     * @param   candidate
     *          待检查目录
     * @return  检查结果
     */
    public CriticalPath inspectDirectory(CriticalPathCandidate candidate) {
        return inspectDirectory(candidate, containerEnvDetector.isInContainer(), containerEnvDetector.getBindMounts());
    }

    private CriticalPath inspectDirectory(CriticalPathCandidate candidate, boolean inContainer, List<MountPoint> mounts) {
        return buildResult(candidate.key(), candidate.displayName(), candidate.path(), candidate.severity(),
                inContainer, mounts, true);
    }

    /**
     * 获取按配置位置顺序解析出的外置配置文件绝对路径。
     *
     * @return  外置配置文件路径（如 {@code /root/application.properties}）；
     *          未使用外置配置文件（全部 classpath）时返回 null
     */
    public String resolveConfigFilePath() {
        return resolveExternalConfigLocation();
    }

    /**
     * 检查数据库目录映射状态.
     *
     * @param   inContainer
     *          是否运行在容器中
     * @param   mounts
     *          当前 bind 挂载列表
     * @return  数据库目录检查结果
     */
    private CriticalPath inspectDb(boolean inContainer, List<MountPoint> mounts) {
        String url = environment.getProperty(CONF_DATASOURCE_URL, "");
        if (DatabaseType.fromJdbcUrl(url).orElse(null) != DatabaseType.SQLITE) {
            // 外部数据库场景仍返回 db 目录路径，用于识别闲置挂载
            String externalDbDir = parentDir(environment.getProperty(CONF_DB_PATH, "").trim());
            return new CriticalPath("db", "数据库目录", externalDbDir,
                    MountStatus.EXTERNAL_DB, PathSeverity.INFO,
                    "当前使用外部数据库，无需关心容器内数据库文件映射");
        }
        String dbFile = url.trim().substring(DatabaseType.SQLITE.getJdbcUrlPrefix().length()).trim();
        // 去掉 SQLite URL 可能附带的查询参数（如 ?cache=shared）
        int qIdx = dbFile.indexOf('?');
        if (qIdx >= 0) {
            dbFile = dbFile.substring(0, qIdx);
        }
        String dbDir = parentDir(dbFile);
        if (dbDir == null || dbDir.isBlank()) {
            // URL 异常情况下不参与容器映射判定，避免误报
            return new CriticalPath("db", "数据库目录", dbFile,
                    MountStatus.NOT_APPLICABLE, PathSeverity.INFO, null);
        }
        return buildResult("db", "数据库目录", dbDir, PathSeverity.HIGH, inContainer, mounts, true);
    }

    /**
     * 检查日志目录映射状态.
     *
     * @param   inContainer
     *          是否运行在容器中
     * @param   mounts
     *          当前 bind 挂载列表
     * @return  日志目录检查结果
     */
    private CriticalPath inspectLog(boolean inContainer, List<MountPoint> mounts) {
        // 优先使用 zfile 自定义日志路径配置
        String logPath = environment.getProperty(CONF_LOG_PATH, "");
        if (logPath.isBlank()) {
            // 兼容 Spring Boot 标准 logging.file.name（指向文件，取其父目录）
            String loggingFileName = environment.getProperty(CONF_LOGGING_FILE_NAME, "");
            if (!loggingFileName.isBlank()) {
                String parent = parentDir(loggingFileName);
                if (parent != null) {
                    logPath = parent;
                }
            }
        }
        if (logPath.isBlank()) {
            logPath = environment.getProperty(CONF_LOGGING_FILE_PATH, "");
        }
        if (logPath.isBlank()) {
            return new CriticalPath("log", "日志目录", null,
                    MountStatus.NOT_APPLICABLE, PathSeverity.INFO,
                    "未配置日志路径，无需检查容器映射");
        }
        return buildResult("log", "日志目录", logPath, PathSeverity.MEDIUM, inContainer, mounts, true);
    }

    /**
     * 检查外置配置文件映射状态.
     *
     * @param   inContainer
     *          是否运行在容器中
     * @param   mounts
     *          当前 bind 挂载列表
     * @return  配置文件检查结果
     */
    private CriticalPath inspectConfigFile(boolean inContainer, List<MountPoint> mounts) {
        String configFile = resolveExternalConfigLocation();
        if (configFile == null) {
            // 全部 classpath：未外置配置文件，不视为异常
            return new CriticalPath("config", "配置文件", null,
                    MountStatus.NOT_APPLICABLE, PathSeverity.INFO,
                    "未使用外置配置文件，无需检查容器映射");
        }
        return buildResult("config", "配置文件", configFile, PathSeverity.MEDIUM, inContainer, mounts, false);
    }

    /**
     * 组装挂载检查结果，为容器内未挂载或使用匿名卷的路径生成显式挂载建议。
     *
     * @param   key
     *          条目 key（db / log / config）
     * @param   displayName
     *          中文展示名
     * @param   path
     *          被检查的容器内路径
     * @param   severity
     *          严重级别
     * @param   inContainer
     *          是否运行在容器中
     * @param   mounts
     *          当前 bind 挂载列表
     * @param   dir
     *          true 表示按目录匹配（允许前缀），false 表示按文件精确匹配
     * @return  组装好的 {@link CriticalPath}
     */
    private CriticalPath buildResult(String key, String displayName, String path,
                                     PathSeverity severity, boolean inContainer,
                                     List<MountPoint> mounts, boolean dir) {
        MountStatus status = resolveMountStatus(inContainer, mounts, path, dir);
        // 未映射与匿名卷均需引导用户显式 -v 持久化（匿名卷重建即丢，等价于未持久化）
        boolean needSuggestion = status == MountStatus.UNMOUNTED || status == MountStatus.ANON_VOLUME;
        String suggestion = inContainer && needSuggestion ? buildSuggestion(path, dir) : null;
        return new CriticalPath(key, displayName, path, status, severity, suggestion);
    }

    /**
     * 按 {@link #CONF_CONFIG_LOCATIONS} 顺序查找首个非 classpath 的绝对路径。
     * 返回前去除 optional: 和 file: 前缀，相对路径不参与挂载检查。
     *
     * @return  外置配置文件路径；全部为 classpath 或未配置时返回 null
     */
    private String resolveExternalConfigLocation() {
        for (String confKey : CONF_CONFIG_LOCATIONS) {
            String raw = environment.getProperty(confKey, "");
            if (raw.isBlank()) {
                continue;
            }
            for (String item : raw.split(",")) {
                String location = item.trim();
                if (location.isEmpty()) {
                    continue;
                }
                if (location.startsWith("classpath:") || location.startsWith("optional:classpath:")) {
                    continue;
                }
                // 去掉 optional: / file: 前缀
                String cleaned = stripPrefix(location, "optional:");
                cleaned = stripPrefix(cleaned, "file:");
                if (!cleaned.startsWith("/")) {
                    // 仅外置绝对路径有意义，相对路径无法稳定匹配挂载点
                    continue;
                }
                return cleaned;
            }
        }
        return null;
    }

    /**
     * 解析容器内路径的挂载状态，目录允许匹配祖先挂载，文件要求精确匹配。
     * 匿名卷优先标记为 ANON_VOLUME，避免被只读或已映射状态掩盖持久化风险。
     *
     * @param   inContainer
     *          是否运行在容器中
     * @param   mounts
     *          当前 bind 挂载列表
     * @param   path
     *          被检查的容器内路径
     * @param   dir
     *          true 按目录匹配，false 按文件精确匹配
     * @return  对应挂载状态
     */
    private MountStatus resolveMountStatus(boolean inContainer, List<MountPoint> mounts,
                                           String path, boolean dir) {
        if (!inContainer) {
            return MountStatus.NOT_APPLICABLE;
        }
        for (MountPoint mp : mounts) {
            String mPath = mp.getPath();
            boolean match = path.equals(mPath) || (dir && path.startsWith(mPath + "/"));
            if (match) {
                if (mp.getVolumeType() == VolumeType.ANON_VOLUME) {
                    return MountStatus.ANON_VOLUME;
                }
                return mp.isReadOnly() ? MountStatus.READ_ONLY : MountStatus.MOUNTED;
            }
        }
        return MountStatus.UNMOUNTED;
    }

    /**
     * 取路径的父目录；允许路径以 / 结尾，无父目录时返回 null。
     *
     * @param   path
     *          原始路径
     * @return  父目录路径；无父目录时返回 null
     */
    private String parentDir(String path) {
        if (path == null || path.isBlank()) {
            return null;
        }
        // 相对路径和 Windows 形式的路径只去掉末尾 /：补上开头 / 会把裸文件名的"无父目录"变成根目录
        String normalized = path.startsWith("/")
                ? StringUtils.normalizeAbsolutePath(path)
                : StringUtils.trimEndSlashes(path);
        int idx = normalized.lastIndexOf('/');
        if (idx < 0) {
            return null;
        }
        if (idx == 0) {
            return "/";
        }
        return normalized.substring(0, idx);
    }

    /**
     * 拼接 -v 建议片段，按目录或文件给出对应占位.
     *
     * @param   containerPath
     *          容器内路径
     * @param   dir
     *          true 表示目录，false 表示单文件
     * @return  建议命令片段
     */
    private String buildSuggestion(String containerPath, boolean dir) {
        if (dir) {
            return "建议在 docker run 中添加 -v /your/host/path:" + containerPath;
        }
        // 单文件场景给出具体宿主示例路径（/opt/zfile/<文件名>），便于直接复制，避免用户乱填 /your/host/file 占位
        String fileName = containerPath.substring(containerPath.lastIndexOf('/') + 1);
        return "建议在 docker run 中添加 -v /opt/zfile/" + fileName + ":" + containerPath;
    }

    /**
     * 去掉 value 头部的指定前缀（如果存在）.
     *
     * @param   value
     *          原始字符串
     * @param   prefix
     *          需要剥离的前缀
     * @return  剥离后的字符串
     */
    private String stripPrefix(String value, String prefix) {
        return value.startsWith(prefix) ? value.substring(prefix.length()) : value;
    }

}