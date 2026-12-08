package im.zhaojun.zfile.core.exception.biz;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import lombok.Getter;

/**
 * 访问受限制的存储源文件或目录时的异常。
 *
 * @author zhaojun
 */
@Getter
public class StorageSourceFileForbiddenAccessBizException extends BizException {

    private final Integer storageId;

    private final String path;

    public StorageSourceFileForbiddenAccessBizException(Integer storageId, String path) {
        super(ErrorCode.BIZ_STORAGE_SOURCE_FILE_FORBIDDEN);
        this.storageId = storageId;
        this.path = path;
    }

    public StorageSourceFileForbiddenAccessBizException(Integer storageId, String path, String message, Throwable cause) {
        super(ErrorCode.BIZ_STORAGE_SOURCE_FILE_FORBIDDEN, message, cause);
        this.storageId = storageId;
        this.path = path;
    }

}