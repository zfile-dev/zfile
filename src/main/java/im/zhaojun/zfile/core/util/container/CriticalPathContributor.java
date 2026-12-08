package im.zhaojun.zfile.core.util.container;

/**
 * 由业务模块追加的关键目录，与数据库、日志目录一起参与容器挂载检查。
 *
 * @author zhaojun
 */
public interface CriticalPathContributor {

    /**
     * 获取需要检查的目录。
     *
     * @return  待检查目录；对应功能未使用时返回 null，此时不展示该目录
     */
    CriticalPathCandidate candidate();

}