package im.zhaojun.zfile.core.exception.status;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;

/**
 * 请求资源不存在的异常，对应 HTTP 404。
 *
 * @author zhaojun
 */
public class NotFoundAccessException extends BizException {

    public NotFoundAccessException(ErrorCode errorCode) {
        super(errorCode);
    }

    public NotFoundAccessException(ErrorCode errorCode, Throwable cause) {
        super(errorCode, cause);
    }

}