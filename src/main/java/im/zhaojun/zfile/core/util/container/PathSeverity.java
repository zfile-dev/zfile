package im.zhaojun.zfile.core.util.container;

/**
 * 关键路径告警级别，用于前端样式和引导提示。
 * HIGH：数据丢失风险；MEDIUM：影响排查或使用体验。
 * LOW：部署参考；INFO：信息提示，不视为异常。
 *
 * @author zhaojun
 */
public enum PathSeverity {

    HIGH,

    MEDIUM,

    LOW,

    INFO

}