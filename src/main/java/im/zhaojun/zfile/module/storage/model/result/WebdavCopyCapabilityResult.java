package im.zhaojun.zfile.module.storage.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "WebDAV 跨目录文件复制能力探测结果")
public class WebdavCopyCapabilityResult {

    @Schema(description = "是否找到可用的复制方式且已清理探测文件")
    private boolean success;

    @Schema(description = "跨目录 COPY 是否可用，null 表示未探测")
    private Boolean directCopySupported;

    @Schema(description = "服务端 COPY+MOVE 回退是否可用，null 表示未探测")
    private Boolean serverSideFallbackSupported;

    @Schema(description = "流式下载再上传回退是否可用，null 表示未探测")
    private Boolean streamFallbackSupported;

    @Schema(description = "建议的回退级别", example = "serverSide")
    private String recommendedFallbackLevel;

    @Schema(description = "探测结果说明")
    private String message;

    @Schema(description = "探测临时目录是否已清理")
    private boolean cleanupSuccess;

    @Schema(description = "耗时(毫秒)")
    private long costMs;

}