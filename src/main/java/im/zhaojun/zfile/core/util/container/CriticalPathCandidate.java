package im.zhaojun.zfile.core.util.container;

/**
 * 待检查挂载状态的目录。
 *
 * @param   key
 *          唯一标识
 * @param   displayName
 *          中文展示名
 * @param   path
 *          容器内绝对路径
 * @param   severity
 *          未持久化时的严重级别
 *
 * @author zhaojun
 */
public record CriticalPathCandidate(String key, String displayName, String path, PathSeverity severity) {

}