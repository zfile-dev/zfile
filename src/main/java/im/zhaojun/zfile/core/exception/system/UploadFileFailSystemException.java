package im.zhaojun.zfile.core.exception.system;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.SystemException;
import lombok.Getter;


/**
 * 上传文件失败的系统异常。
 *
 * @author zhaojun
 */
@Getter
public class UploadFileFailSystemException extends SystemException {

    private final String storageType;

    private final String uploadPath;

    private final Long inputStreamAvailable;

    private final int responseCode;

    private final String responseBody;

    public UploadFileFailSystemException(String storageType, String uploadPath, Long inputStreamAvailable, int responseCode, String responseBody) {
        this(storageType, uploadPath, inputStreamAvailable, responseCode, responseBody, null);
    }

    public UploadFileFailSystemException(String storageType, String uploadPath, Long inputStreamAvailable, int responseCode, String responseBody, Throwable cause) {
        super(ErrorCode.BIZ_UPLOAD_FILE_ERROR, cause);
        this.storageType = storageType;
        this.uploadPath = uploadPath;
        this.inputStreamAvailable = inputStreamAvailable;
        this.responseCode = responseCode;
        this.responseBody = responseBody;
    }

}