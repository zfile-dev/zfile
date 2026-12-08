package im.zhaojun.zfile.module.storage.extension;

import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;

/**
 * 按路径的访问规则：在存储源权限之外，进一步限制用户能看到、下载或操作的文件。
 * 路径均为含用户根目录的完整路径。
 *
 * @author zhaojun
 */
public interface FileAccessRules {

    /**
     * 当前是否有生效的访问规则。没有时其余方法一律放行，调用方可据此跳过逐项判断。
     *
     * @return  有生效规则时返回 true
     */
    boolean isEnforced();

    /**
     * 用户能否直接访问该路径。仅在列表中隐藏的路径不可见，但仍可直接访问。
     *
     * @param   userId
     *          用户 ID
     * @param   storageId
     *          存储源 ID
     * @param   path
     *          完整路径
     * @param   fileType
     *          文件类型
     * @return  允许访问时返回 true
     */
    boolean isViewAllowed(Integer userId, Integer storageId, String path, FileTypeEnum fileType);

    /**
     * 用户能否下载该文件。
     *
     * @param   userId
     *          用户 ID
     * @param   storageId
     *          存储源 ID
     * @param   path
     *          完整路径
     * @return  允许下载时返回 true
     */
    boolean isDownloadAllowed(Integer userId, Integer storageId, String path);

    /**
     * 校验用户能操作该路径，不允许时抛出业务异常。
     *
     * @param   userId
     *          用户 ID
     * @param   storageId
     *          存储源 ID
     * @param   path
     *          完整路径
     * @param   fileType
     *          文件类型
     */
    void requireOperationAllowed(Integer userId, Integer storageId, String path, FileTypeEnum fileType);

}