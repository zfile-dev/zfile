package im.zhaojun.zfile.module.mcp;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.biz.StorageSourceIllegalOperationBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import tools.jackson.databind.node.ObjectNode;

public final class McpErrors {

    private McpErrors() {
    }

    public static ObjectNode detail(String code, String message, boolean retryable) {
        return JsonUtil.createObject().put("code", code)
                .put("message", McpOutputSanitizer.errorMessage(message)).put("retryable", retryable);
    }

    public static ObjectNode from(Exception failure, String folderPasswordField) {
        if (failure instanceof McpProtocolHandler.InvalidArguments invalid) {
            var error = detail(invalid.missing ? "MISSING_ARGUMENT" : "INVALID_ARGUMENT", invalid.getMessage(), false);
            if (!invalid.parameters.isEmpty()) {
                error.set("parameters", JsonUtil.toJsonNode(invalid.parameters));
            }
            return error;
        }
        if (failure instanceof BizException biz) {
            int status = biz.getHttpStatus();
            var error = detail(biz.getCode(), biz.getMessage(), status == 429 || status == 503)
                    .put("httpStatus", status);
            if (biz instanceof StorageSourceIllegalOperationBizException denied) {
                error.put("requiredPermission", denied.getAction());
            }
            if (ErrorCode.BIZ_SHARE_PASSWORD_ERROR.getCode().equals(biz.getCode())) {
                error.putArray("parameters").add("password");
            } else if (folderPasswordField != null && (ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_REQUIRED.getCode().equals(biz.getCode())
                    || ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_ERROR.getCode().equals(biz.getCode()))) {
                error.putArray("parameters").add(folderPasswordField);
            }
            return error;
        }
        return detail("INTERNAL_ERROR", "工具执行失败", false);
    }

}