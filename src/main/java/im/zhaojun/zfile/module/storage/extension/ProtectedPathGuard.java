package im.zhaojun.zfile.module.storage.extension;

/**
 * 系统自用、不允许通过文件操作修改的路径。
 *
 * @author zhaojun
 */
public interface ProtectedPathGuard {

    /**
     * 校验路径可被修改，与受保护路径重叠时抛出业务异常。
     *
     * @param   fullPath
     *          含用户根目录的完整路径
     */
    void checkMutablePath(String fullPath);

}