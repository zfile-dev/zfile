package im.zhaojun.zfile.core.util.container;

import lombok.Getter;

/**
 * 关键路径的挂载检查结果。
 *
 * @author zhaojun
 */
@Getter
public final class CriticalPath {

    /**
     * 唯一标识，如 db / log / config.
     */
    private final String key;

    /**
     * 中文展示名，如 “数据库目录”.
     */
    private final String displayName;

    private final String containerPath;

    private final MountStatus status;

    private final PathSeverity severity;

    /**
     * 修复建议（如建议的 -v 参数片段），允许为空.
     */
    private final String suggestion;

    public CriticalPath(String key,
                        String displayName,
                        String containerPath,
                        MountStatus status,
                        PathSeverity severity,
                        String suggestion) {
        this.key = key;
        this.displayName = displayName;
        this.containerPath = containerPath;
        this.status = status;
        this.severity = severity;
        this.suggestion = suggestion;
    }

}