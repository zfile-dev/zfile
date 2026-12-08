package im.zhaojun.zfile.core.exception.biz;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import lombok.Getter;

/**
 * 存储源初始化失败时的异常。
 *
 * @author zhaojun
 */
@Getter
public class InitializeStorageSourceBizException extends BizException {

    private final Integer storageId;

    public InitializeStorageSourceBizException(String message, Integer storageId) {
        super(ErrorCode.BIZ_STORAGE_INIT_ERROR, message);
        this.storageId = storageId;
    }

    public InitializeStorageSourceBizException(String message, Integer storageId, Throwable cause) {
        super(ErrorCode.BIZ_STORAGE_INIT_ERROR, message, cause);
        this.storageId = storageId;
    }

}