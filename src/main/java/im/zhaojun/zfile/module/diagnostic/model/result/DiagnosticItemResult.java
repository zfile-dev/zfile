package im.zhaojun.zfile.module.diagnostic.model.result;

import im.zhaojun.zfile.module.diagnostic.model.enums.DiagnosticItemState;
import im.zhaojun.zfile.module.diagnostic.model.enums.DiagnosticStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 单项系统诊断结果；state 为 PENDING 或 RUNNING 时，status 与 message 为空。
 *
 * @author zhaojun
 */
@Data
@Schema(description = "单项系统诊断结果")
public class DiagnosticItemResult {

    @Schema(description = "稳定诊断项标识")
    private String key;

    @Schema(description = "诊断分类")
    private String category;

    @Schema(description = "诊断项名称")
    private String name;

    @Schema(description = "诊断执行阶段")
    private DiagnosticItemState state = DiagnosticItemState.PENDING;

    @Schema(description = "诊断状态，仅执行阶段为 FINISHED 时有值")
    private DiagnosticStatus status;

    @Schema(description = "诊断摘要")
    private String message;

    @Schema(description = "诊断耗时，未执行网络或 IO 探测时为 0")
    private long costMs;

    @Schema(description = "已脱敏的诊断详情")
    private Map<String, String> details = new LinkedHashMap<>();

    /**
     * 构建诊断结果。
     *
     * @param   key
     *          稳定诊断项标识
     * @param   category
     *          诊断分类
     * @param   name
     *          诊断项名称
     * @param   status
     *          诊断状态
     * @param   message
     *          诊断摘要
     * @param   costMs
     *          诊断耗时
     * @return  诊断结果
     */
    public static DiagnosticItemResult of(String key, String category, String name,
                                          DiagnosticStatus status, String message, long costMs) {
        DiagnosticItemResult result = of(status, message, costMs);
        result.setKey(key);
        result.setCategory(category);
        result.setName(name);
        return result;
    }

    /**
     * 构建尚未填入诊断项标识、分类和名称的诊断结果。
     *
     * @param   status
     *          诊断状态
     * @param   message
     *          诊断摘要
     * @param   costMs
     *          诊断耗时
     * @return  诊断结果
     */
    public static DiagnosticItemResult of(DiagnosticStatus status, String message, long costMs) {
        DiagnosticItemResult result = new DiagnosticItemResult();
        result.setState(DiagnosticItemState.FINISHED);
        result.setStatus(status);
        result.setMessage(message);
        result.setCostMs(costMs);
        return result;
    }

    /**
     * 构建尚未执行的诊断项占位结果。
     *
     * @param   key
     *          稳定诊断项标识
     * @param   category
     *          诊断分类
     * @param   name
     *          诊断项名称
     * @return  处于排队阶段的诊断项
     */
    public static DiagnosticItemResult pending(String key, String category, String name) {
        DiagnosticItemResult result = new DiagnosticItemResult();
        result.setKey(key);
        result.setCategory(category);
        result.setName(name);
        result.setState(DiagnosticItemState.PENDING);
        return result;
    }

    /**
     * 基于当前诊断项复制出执行中的占位结果。
     *
     * @return  处于执行阶段的诊断项
     */
    public DiagnosticItemResult running() {
        DiagnosticItemResult result = pending(key, category, name);
        result.setState(DiagnosticItemState.RUNNING);
        return result;
    }

    /**
     * 添加一条详情，value 为 null 时忽略，否则以 {@link String#valueOf(Object)} 保存。
     * 本方法不做脱敏，调用方须传入已脱敏的内容。
     *
     * @param   name
     *          详情名称
     * @param   value
     *          详情内容
     * @return  当前结果
     */
    public DiagnosticItemResult detail(String name, Object value) {
        if (value != null) {
            details.put(name, String.valueOf(value));
        }
        return this;
    }

}