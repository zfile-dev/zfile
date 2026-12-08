package im.zhaojun.zfile.module.storage.extension;

import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import org.springframework.stereotype.Component;

/**
 * 不附加访问规则的默认实现，没有其他 {@link FileAccessRules} 时生效。
 *
 * @author zhaojun
 */
@Component
public class UnrestrictedFileAccessRules implements FileAccessRules {

    @Override
    public boolean isEnforced() {
        return false;
    }

    @Override
    public boolean isViewAllowed(Integer userId, Integer storageId, String path, FileTypeEnum fileType) {
        return true;
    }

    @Override
    public boolean isDownloadAllowed(Integer userId, Integer storageId, String path) {
        return true;
    }

    @Override
    public void requireOperationAllowed(Integer userId, Integer storageId, String path, FileTypeEnum fileType) {
    }

}