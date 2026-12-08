package im.zhaojun.zfile.core.exception.status;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;

/**
 * 已认证用户无权访问资源的异常，对应 HTTP 403。
 *
 * @author zhaojun
 */
public class ForbiddenAccessException extends BizException {

    public ForbiddenAccessException(ErrorCode errorCode) {
        super(errorCode);
    }

}