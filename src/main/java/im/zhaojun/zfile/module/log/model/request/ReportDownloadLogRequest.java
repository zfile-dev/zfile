package im.zhaojun.zfile.module.log.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 前端上报下载日志请求
 *
 * @author zhaojun
 */
@Data
public class ReportDownloadLogRequest {

    @Schema(description = "存储源 key")
    private String storageKey;

    @Schema(description = "分享链接 key")
    private String shareKey;

    @Schema(description = "文件路径")
    @NotBlank(message = "文件路径不能为空")
    private String path;

    @Schema(description = "下载类型")
    @NotBlank(message = "下载类型不能为空")
    private String downloadType;

    @Schema(description = "文件数量")
    private Integer fileCount = 1;

    @Schema(description = "文件列表（JSON）")
    private String fileList;

    @Schema(description = "客户端时间戳（毫秒）")
    private Long timestamp;

}