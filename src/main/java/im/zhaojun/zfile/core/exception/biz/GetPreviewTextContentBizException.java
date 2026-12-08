package im.zhaojun.zfile.core.exception.biz;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import lombok.Getter;

/**
 * 获取预览文件内容失败时的异常。
 *
 * @author zhaojun
 */
@Getter
public class GetPreviewTextContentBizException extends BizException {

    /**
     * 获取预览文件的 URL
     */
    private final String url;

    public GetPreviewTextContentBizException(String url, Throwable cause) {
        super(ErrorCode.SYSTEM_ERROR, cause);
        this.url = url;
    }

}