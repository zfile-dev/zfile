package im.zhaojun.zfile.module.link.model.request;

import im.zhaojun.zfile.core.model.request.PaginationRequest;
import im.zhaojun.zfile.core.util.DateUtils;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.springframework.format.annotation.DateTimeFormat;

import java.util.Date;
import java.util.List;

/**
 * 查询下载日志请求参数
 *
 * @author zhaojun
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class QueryDownloadLogRequest extends PaginationRequest {

    @Schema(title="文件路径")
    private String path;

    @Schema(title="存储源 key")
    private String storageKey;

    @Schema(title="下载类型（多选）", example = "directLink",
            description = "可选 directLink/shortLink/proxyDownload/file/fileBatch/filePackage/share/shareBatch/sharePackage/preview；空 = 全部类型")
    private List<String> downloadType;

    @Schema(title="短链 key")
    private String shortKey;

    @Schema(title="访问时间")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private List<Date> searchDate;

    @Schema(title="访问 ip")
    private String ip;

    @Schema(title="访问 user_agent")
    private String userAgent;

    @Schema(title="访问 referer")
    private String referer;

    public Date getDateFrom() {
        return DateUtils.beginOfFirstDay(searchDate);
    }

    public Date getDateTo() {
        return DateUtils.endOfLastDay(searchDate);
    }

}