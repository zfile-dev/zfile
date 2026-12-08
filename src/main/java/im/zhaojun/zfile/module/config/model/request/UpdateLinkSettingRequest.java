package im.zhaojun.zfile.module.config.model.request;

import im.zhaojun.zfile.module.config.model.dto.LinkExpireDTO;
import im.zhaojun.zfile.module.link.model.enums.RefererTypeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "直链设置请求参数类")
public class UpdateLinkSettingRequest {

    @Schema(title = "是否记录直链下载日志", example = "true")
    private Boolean recordDirectLinkDownloadLog;

    @Schema(title = "是否记录短链下载日志", example = "true")
    private Boolean recordShortLinkDownloadLog;

    @Schema(title = "是否记录代理下载日志", example = "true")
    private Boolean recordProxyDownloadLog;

    @Schema(title = "是否记录前端下载日志（文件列表、分享页下载）", example = "true")
    private Boolean recordFrontendDownloadLog;

    @Schema(title = "是否记录预览日志", example = "false")
    private Boolean recordPreviewLog;

    @Schema(title = "是否允许在线预览可执行内容（HTML/SVG 等）", example = "false")
    private Boolean allowActiveContentPreview;

    @Schema(title = "直链 Referer 防盗链类型")
    private RefererTypeEnum refererType;

    @Schema(title = "直链 Referer 是否允许为空")
    private Boolean refererAllowEmpty;

    @Schema(title = "直链 Referer 值")
    private String refererValue;

    @Schema(title = "直链地址前缀")
    private String directLinkPrefix;

    @Schema(title = "是否显示生成短链功能", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
    private Boolean showShortLink;

    @Schema(title = "是否显示生成路径链接功能", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
    private Boolean showPathLink;

    @Schema(title = "限制直链下载秒数", example = "60")
    private Integer linkLimitSecond;

    @Schema(title = "限制直链下载次数", example = "10")
    private Integer linkDownloadLimit;

    @Schema(title = "短链过期时间设置", example = "[{value: 1, unit: \"day\"}, {value: 1, unit: \"week\"}, {value: 1, unit: \"month\"}, {value: 1, unit: \"year\"}]")
    private List<LinkExpireDTO> linkExpireTimes;

}