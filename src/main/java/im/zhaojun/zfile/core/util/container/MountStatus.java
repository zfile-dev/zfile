package im.zhaojun.zfile.core.util.container;

/**
 * 关键路径挂载状态。
 *
 * @author zhaojun
 */
public enum MountStatus {

    /**
     * 已正确 bind 到宿主，且可写.
     */
    MOUNTED,

    /**
     * 已 bind 到宿主，但只读，无法写入.
     */
    READ_ONLY,

    /**
     * 容器内但未 bind 到宿主，重启后会丢失.
     */
    UNMOUNTED,

    /**
     * 命中 Docker 匿名卷（VOLUME 指令自动创建、随机名），容器重建即丢，需显式 -v.
     */
    ANON_VOLUME,

    /**
     * 数据库使用外部 DB（如 MySQL），不依赖容器文件系统.
     */
    EXTERNAL_DB,

    /**
     * 当前环境无需关注（非容器环境或路径未启用）.
     */
    NOT_APPLICABLE

}