package im.zhaojun.zfile.module.storage.extension;

import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;

/**
 * 目录整体删除、移动、改名或复制前，校验随目录一起变动的内容，不允许时抛出业务异常。
 * 调用方在整棵目录校验通过后才执行存储操作。
 *
 * @author zhaojun
 */
public interface FolderOperationGuard {

    /**
     * 校验目录操作。
     *
     * @param   fileService
     *          存储源服务
     * @param   sourcePath
     *          源目录，相对用户根目录
     * @param   targetPath
     *          目标目录，相对用户根目录；删除时为 null
     * @param   operation
     *          操作类型
     */
    void check(AbstractBaseFileService<?> fileService, String sourcePath, String targetPath,
               FileOperatorTypeEnum operation);

}