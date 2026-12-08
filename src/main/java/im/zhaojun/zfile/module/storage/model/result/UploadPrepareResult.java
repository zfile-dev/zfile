package im.zhaojun.zfile.module.storage.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 上传准备结果，含上传地址和冲突决策确定的最终文件名。
 *
 * @author zhaojun
 */
@Data
@Schema(description = "上传准备结果")
public class UploadPrepareResult {

    @Schema(title = "上传地址, 跳过时为空")
    private String uploadUrl;

    @Schema(title = "最终文件名")
    private String finalName;

    @Schema(title = "是否跳过上传")
    private boolean skipped;

    @Schema(title = "是否发生了重命名")
    private boolean renamed;

    /**
     * 构造一个需要上传的准备结果.
     *
     * @param   uploadUrl
     *          上传地址
     * @param   decision
     *          冲突决策
     * @return  上传准备结果
     */
    public static UploadPrepareResult upload(String uploadUrl, UploadConflictDecision decision) {
        UploadPrepareResult result = base(decision);
        result.setUploadUrl(uploadUrl);
        return result;
    }

    /**
     * 构造一个跳过上传的准备结果.
     *
     * @param   decision
     *          冲突决策
     * @return  上传准备结果
     */
    public static UploadPrepareResult skipped(UploadConflictDecision decision) {
        UploadPrepareResult result = base(decision);
        result.setSkipped(true);
        return result;
    }

    private static UploadPrepareResult base(UploadConflictDecision decision) {
        UploadPrepareResult result = new UploadPrepareResult();
        result.setFinalName(decision.getName());
        result.setRenamed(decision.isRenamed());
        return result;
    }

}