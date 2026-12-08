package im.zhaojun.zfile.module.storage.model.result.operator;

import lombok.Data;

/**
 * 批量操作结果
 *
 * @author zhaojun
 */
@Data
public class BatchOperatorResult {

    private String name;

    private String path;

    private boolean success;

    private String message;

    private String code;

    private String passwordPath;

    public static BatchOperatorResult success(String path, String name) {
        BatchOperatorResult batchOperatorResult = new BatchOperatorResult();
        batchOperatorResult.setSuccess(true);
        batchOperatorResult.setName(name);
        batchOperatorResult.setPath(path);
        return batchOperatorResult;
    }

    public static BatchOperatorResult fail(String path, String name, String message) {
        BatchOperatorResult batchOperatorResult = new BatchOperatorResult();
        batchOperatorResult.setSuccess(false);
        batchOperatorResult.setName(name);
        batchOperatorResult.setPath(path);
        batchOperatorResult.setMessage(message);
        return batchOperatorResult;
    }

    public static BatchOperatorResult fail(String path, String name, String message, String code, String passwordPath) {
        BatchOperatorResult batchOperatorResult = fail(path, name, message);
        batchOperatorResult.setCode(code);
        batchOperatorResult.setPasswordPath(passwordPath);
        return batchOperatorResult;
    }

}