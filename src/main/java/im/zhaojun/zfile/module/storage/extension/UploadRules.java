package im.zhaojun.zfile.module.storage.extension;

import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;

/**
 * 上传规则：限制写入存储源的文件名称与路径，不符合时抛出业务异常。路径均为含用户根目录的完整路径。
 *
 * @author zhaojun
 */
public interface UploadRules {

    /**
     * 校验写入文件或新建目录。
     *
     * @param   storageId
     *          存储源 ID
     * @param   fullPath
     *          目标完整路径
     * @param   fileType
     *          写入的类型
     */
    void checkUpload(Integer storageId, String fullPath, FileTypeEnum fileType);

    /**
     * 校验重命名或移动后的目标。
     *
     * @param   storageId
     *          存储源 ID
     * @param   sourceFullPath
     *          源完整路径
     * @param   targetFullPath
     *          目标完整路径
     * @param   fileType
     *          文件类型
     */
    void checkRename(Integer storageId, String sourceFullPath, String targetFullPath, FileTypeEnum fileType);

}