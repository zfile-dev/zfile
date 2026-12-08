package im.zhaojun.zfile.module.storage.extension;

import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import org.springframework.stereotype.Component;

/**
 * 不校验目录内容的默认实现，没有其他 {@link FolderOperationGuard} 时生效。
 *
 * @author zhaojun
 */
@Component
public class NoopFolderOperationGuard implements FolderOperationGuard {

    @Override
    public void check(AbstractBaseFileService<?> fileService, String sourcePath, String targetPath,
                      FileOperatorTypeEnum operation) {
    }

}