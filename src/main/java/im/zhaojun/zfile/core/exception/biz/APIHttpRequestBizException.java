package im.zhaojun.zfile.core.exception.biz;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import lombok.Getter;

/**
 * 第三方 API 返回非预期状态时的异常，包含请求地址、响应状态码和响应内容；状态为 4xx/5xx 时原始的 RestClientResponseException 作为 cause。
 *
 * @author zhaojun
 */
@Getter
public class APIHttpRequestBizException extends BizException {

    private final String url;

    private final int responseCode;

    private final String responseBody;

    public APIHttpRequestBizException(ErrorCode errorCode, String url, int responseCode, String responseBody,
                                      Throwable cause) {
        super(errorCode, cause);
        this.url = url;
        this.responseCode = responseCode;
        this.responseBody = responseBody;
    }

}