package im.zhaojun.zfile.core.exception.biz;


import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import lombok.Getter;

/**
 * 文件路径不合法或存在目录穿越风险时的异常。
 *
 * @author zhaojun
 */
@Getter
public class FilePathSecurityBizException extends BizException {

    private final String path;

    public FilePathSecurityBizException(String path) {
        super(ErrorCode.BIZ_FILE_PATH_ILLEGAL);
        this.path = path;
    }

}