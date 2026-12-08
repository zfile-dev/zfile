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
 * @author zhaojun
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class QueryShortLinkLogRequest extends PaginationRequest {

    @Schema(title="搜索关键词", description="模糊匹配短链 key 或文件路径")
    private String keyword;

    @Schema(title="存储源 id")
    private String storageId;

    @Schema(title="创建用户 ID")
    private Integer userId;

    @Schema(title="用户关键词", description="模糊匹配用户名、昵称或邮箱，与用户 ID 互斥")
    private String userKeyword;

    @Schema(title="访问时间")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private List<Date> searchDate;

    public Date getDateFrom() {
        return DateUtils.beginOfFirstDay(searchDate);
    }

    public Date getDateTo() {
        return DateUtils.endOfLastDay(searchDate);
    }

}