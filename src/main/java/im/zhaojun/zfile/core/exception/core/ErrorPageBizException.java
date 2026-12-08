package im.zhaojun.zfile.core.exception.core;

import im.zhaojun.zfile.core.exception.ErrorCode;

/**
 * 用于浏览器页面访问的业务异常，异常处理器按 code 和 message 跳转错误页。
 * Axios 请求或重定向失败时返回 JSON 错误。
 *
 * @author zhaojun
 */
public class ErrorPageBizException extends BizException {

    private static final long serialVersionUID = 8312907182931723379L;

    public ErrorPageBizException(ErrorCode errorCode) {
        super(errorCode);
    }

    public ErrorPageBizException(ErrorCode errorCode, Throwable cause) {
        super(errorCode, cause);
    }

    public ErrorPageBizException(ErrorCode errorCode, String message) {
        super(errorCode, message);
    }

    public ErrorPageBizException(ErrorCode errorCode, String message, Throwable cause) {
        super(errorCode, message, cause);
    }

    public ErrorPageBizException(BizException cause, String message) {
        super(cause, message);
    }

}