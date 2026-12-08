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
 * 查询登录日志请求参数
 *
 * @author zhaojun
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class QueryLoginLogRequest extends PaginationRequest {

    @Schema(title="用户名")
    private String username;

    @Schema(title="密码")
    private String password;

    @Schema(title="IP")
    private String ip;

    @Schema(title="User-Agent")
    private String userAgent;

    @Schema(title="来源")
    private String referer;

    @Schema(title="登录结果")
    private String result;

    @Schema(title="访问时间")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private List<Date> searchDate;

    /**
     * 获取查询开始时间.
     *
     * @return  查询开始时间，未选择日期时返回 null
     */
    public Date getDateFrom() {
        return DateUtils.beginOfFirstDay(searchDate);
    }

    /**
     * 获取查询结束时间.
     *
     * @return  查询结束时间，未选择日期时返回 null
     */
    public Date getDateTo() {
        return DateUtils.endOfLastDay(searchDate);
    }

}