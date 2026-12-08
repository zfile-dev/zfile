package im.zhaojun.zfile.core.exception.core;

import im.zhaojun.zfile.core.exception.ErrorCode;
import lombok.Getter;

/**
 * 业务异常，该类异常用户可自行处理，无需记录日志，属于正常业务流程中的异常. 如: 用户名密码错误, 未登录等.
 *
 * <p>只能由 {@link ErrorCode} 构造，错误码和 HTTP 状态码都取自 ErrorCode，状态码的选择规则见 ErrorCode.
 *
 * @author zhaojun
 */
@Getter
public class BizException extends RuntimeException {

    private static final long serialVersionUID = 8312907182931723379L;

    private final String code;

    private final int httpStatus;

    /**
     * 使用 ErrorCode 的错误码、HTTP 状态码和固定文案。
     *
     * @param   errorCode
     *          错误码枚举
     */
    public BizException(ErrorCode errorCode) {
        this(errorCode, errorCode.getMessage(), null);
    }

    /**
     * 使用 ErrorCode 的错误码、HTTP 状态码和固定文案，并保留原始异常。
     *
     * @param   errorCode
     *          错误码枚举
     * @param   cause
     *          错误原因
     */
    public BizException(ErrorCode errorCode, Throwable cause) {
        this(errorCode, errorCode.getMessage(), cause);
    }

    /**
     * 使用 ErrorCode 的错误码和 HTTP 状态码，但用动态消息覆盖 ErrorCode 的固定文案。
     *
     * @param   errorCode
     *          错误码枚举（提供 code 和 httpStatus）
     * @param   message
     *          动态错误信息（覆盖 errorCode.message）
     */
    public BizException(ErrorCode errorCode, String message) {
        this(errorCode, message, null);
    }

    /**
     * 使用 ErrorCode 的错误码和 HTTP 状态码，以动态消息覆盖固定文案，并保留原始异常。
     *
     * @param   errorCode
     *          错误码枚举（提供 code 和 httpStatus）
     * @param   message
     *          动态错误信息（覆盖 errorCode.message）
     * @param   cause
     *          错误原因
     */
    public BizException(ErrorCode errorCode, String message, Throwable cause) {
        super(message, cause);
        this.code = errorCode.getCode();
        this.httpStatus = errorCode.getHttpStatus();
    }

    /**
     * 为业务异常补充上下文后重新抛出，保留原异常的错误码和 HTTP 状态码。
     *
     * @param   cause
     *          原业务异常
     * @param   message
     *          包含上下文的错误信息
     */
    public BizException(BizException cause, String message) {
        super(message, cause);
        this.code = cause.getCode();
        this.httpStatus = cause.getHttpStatus();
    }

}