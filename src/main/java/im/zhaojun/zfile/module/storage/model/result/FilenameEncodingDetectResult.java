package im.zhaojun.zfile.module.storage.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "文件名编码检测结果")
public class FilenameEncodingDetectResult {

    @Schema(description = "是否成功连接并读取了文件名")
    private boolean success;

    @Schema(description = "推荐的编码，无法确定时为空", example = "GBK")
    private String recommendedEncoding;

    @Schema(description = "能解码文件名的候选编码，按可能性从高到低排列")
    private List<Candidate> candidates = new ArrayList<>();

    @Schema(description = "参与检测的含非 ASCII 字符的文件名数量")
    private int sampleCount;

    @Schema(description = "检测结果说明")
    private String message;

    @Schema(description = "耗时(毫秒)")
    private long costMs;

    /**
     * 构建检测失败结果.
     *
     * @param   message
     *          失败说明
     *
     * @return  检测结果
     */
    public static FilenameEncodingDetectResult fail(String message) {
        FilenameEncodingDetectResult result = new FilenameEncodingDetectResult();
        result.setSuccess(false);
        result.setMessage(message);
        return result;
    }

    @Data
    @Schema(description = "候选编码")
    public static class Candidate {

        @Schema(description = "编码名称，与编码格式下拉框的选项值一致", example = "GBK")
        private String encoding;

        @Schema(description = "按该编码能正确解码的文件名数量")
        private int decodedCount;

        @Schema(description = "按该编码解码后的示例文件名，无法解码的字节显示为 �")
        private List<String> sampleNames;

    }

}