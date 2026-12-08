package im.zhaojun.zfile.core.exception.biz;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import lombok.Getter;

/**
 * 上传受限制的文件时的异常。
 *
 * @author zhaojun
 */
@Getter
public class StorageSourceUploadFileNotAllowedBizException extends BizException {

    private final Integer storageId;

    public StorageSourceUploadFileNotAllowedBizException(Integer storageId) {
        super(ErrorCode.BIZ_UPLOAD_FILE_TYPE_NOT_ALLOWED);
        this.storageId = storageId;
    }

    public StorageSourceUploadFileNotAllowedBizException(Integer storageId, String message, Throwable cause) {
        super(ErrorCode.BIZ_UPLOAD_FILE_TYPE_NOT_ALLOWED, message, cause);
        this.storageId = storageId;
    }

}