package im.zhaojun.zfile.module.storage.controller.tus;

import im.zhaojun.zfile.core.exception.ErrorCode;

/**
 * tus 会话转存到存储源的执行结果.
 *
 * @param   success
 *          是否已写入存储源或按冲突策略跳过
 * @param   skipped
 *          是否按冲突策略跳过写入
 * @param   finalName
 *          写入存储源的最终文件名，按冲突策略重命名后可能与原文件名不同；跳过或失败时为 null
 * @param   httpStatus
 *          失败时在上传请求中直接返回的 HTTP 状态码
 * @param   errorCode
 *          失败时在完成请求中返回的业务错误码
 * @param   message
 *          失败原因
 * @author zhaojun
 */
record TusUploadCompletionOutcome(boolean success, boolean skipped, String finalName,
                                 int httpStatus, String errorCode, String message) {

    static TusUploadCompletionOutcome written(String finalName) {
        return new TusUploadCompletionOutcome(true, false, finalName, 0, null, null);
    }

    static TusUploadCompletionOutcome skippedWrite() {
        return new TusUploadCompletionOutcome(true, true, null, 0, null, null);
    }

    static TusUploadCompletionOutcome failed(int httpStatus, String errorCode, String message) {
        return new TusUploadCompletionOutcome(false, false, null, httpStatus, errorCode, message);
    }

    static TusUploadCompletionOutcome failed(int httpStatus, ErrorCode errorCode, String message) {
        return failed(httpStatus, errorCode.getCode(), message);
    }

}