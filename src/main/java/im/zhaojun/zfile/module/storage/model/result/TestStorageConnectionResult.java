package im.zhaojun.zfile.module.storage.model.result;

import im.zhaojun.zfile.core.util.LogSanitizer;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "存储源连接测试结果")
public class TestStorageConnectionResult {

    @Schema(description = "是否连接成功")
    private boolean success;

    @Schema(description = "结果说明")
    private String message;

    @Schema(description = "耗时(毫秒)")
    private long costMs;

    public void setMessage(String message) {
        this.message = LogSanitizer.sanitizeAuditMessage(message);
    }

    /**
     * 构建成功结果.
     *
     * @param   costMs
     *          耗时(毫秒)
     *
     * @return  测试结果
     */
    public static TestStorageConnectionResult ok(long costMs) {
        TestStorageConnectionResult result = new TestStorageConnectionResult();
        result.setSuccess(true);
        result.setCostMs(costMs);
        result.setMessage("连接成功");
        return result;
    }

    /**
     * 构建失败结果.
     *
     * @param   message
     *          失败原因
     *
     * @param   costMs
     *          耗时(毫秒)
     *
     * @return  测试结果
     */
    public static TestStorageConnectionResult fail(String message, long costMs) {
        TestStorageConnectionResult result = new TestStorageConnectionResult();
        result.setSuccess(false);
        result.setMessage(message);
        result.setCostMs(costMs);
        return result;
    }

}