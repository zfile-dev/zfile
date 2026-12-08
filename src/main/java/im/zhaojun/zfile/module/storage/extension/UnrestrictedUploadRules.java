package im.zhaojun.zfile.module.storage.extension;

import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import org.springframework.stereotype.Component;

/**
 * 不附加上传规则的默认实现，没有其他 {@link UploadRules} 时生效。
 *
 * @author zhaojun
 */
@Component
public class UnrestrictedUploadRules implements UploadRules {

    @Override
    public void checkUpload(Integer storageId, String fullPath, FileTypeEnum fileType) {
    }

    @Override
    public void checkRename(Integer storageId, String sourceFullPath, String targetFullPath, FileTypeEnum fileType) {
    }

}