package im.zhaojun.zfile.module.storage.model.result;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 单个上传条目的冲突预检结果.
 *
 * @author zhaojun
 */
@Data
@Schema(description = "上传冲突预检结果")
public class UploadConflictCheckResult {

    @Schema(title = "前端关联 id, 原样回传")
    private String id;

    @Schema(title = "上传目录")
    private String path;

    @Schema(title = "文件名")
    private String name;

    @Schema(title = "目标是否已存在")
    private boolean exists;

    @Schema(title = "已存在条目的类型")
    private FileTypeEnum existingType;

    @Schema(title = "重命名策略下的建议名")
    private String suggestedName;

    @Schema(title = "是否与同名目录冲突")
    private boolean directoryConflict;

    @Schema(title = "目标远端不存在, 但与同批次其它待上传项重名")
    private boolean batchConflict;

    @Schema(title = "是否可写入")
    private boolean writable = true;

    @Schema(title = "错误码, 不可写时返回")
    private String errorCode;

    @Schema(title = "错误信息, 不可写时返回")
    private String message;

    /**
     * 由 ErrorCode 枚举的 code 与 message 构造不可写的失败结果.
     *
     * @param   path
     *          上传目录
     * @param   name
     *          文件名
     * @param   errorCode
     *          错误码枚举
     * @return  失败结果
     */
    public static UploadConflictCheckResult failed(String path, String name, ErrorCode errorCode) {
        return failed(path, name, errorCode.getCode(), errorCode.getMessage());
    }

    /**
     * 以自定义错误码和信息构造不可写的失败结果.
     *
     * @param   path
     *          上传目录
     * @param   name
     *          文件名
     * @param   errorCode
     *          错误码
     * @param   message
     *          错误信息
     * @return  失败结果
     */
    public static UploadConflictCheckResult failed(String path, String name, String errorCode, String message) {
        UploadConflictCheckResult result = new UploadConflictCheckResult();
        result.setPath(path);
        result.setName(name);
        result.setWritable(false);
        result.setErrorCode(errorCode);
        result.setMessage(message);
        return result;
    }

}