package im.zhaojun.zfile.module.user.model.request;

import im.zhaojun.zfile.core.util.DateUtils;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.util.Date;
import java.util.List;
import java.util.Set;

/**
 * @author zhaojun
 */
@Data
public class QueryUserRequest {

    private static final String DEFAULT_SORT_FIELD = "id";

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("id", "username", "enable", "createTime");

    @Schema(title="搜索关键词", description="模糊匹配用户名、昵称或邮箱")
    private String keyword;

    @Schema(title="是否启用")
    private Boolean enable;

    @Schema(title="创建时间")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private List<Date> searchDate;

    @Schema(title="排序字段")
    private String sortField = DEFAULT_SORT_FIELD;

    @Schema(title="排序方式")
    private Boolean sortAsc = true;

    @Schema(title="是否隐藏未启用的存储源")
    private Boolean hideDisabledStorage;

    /**
     * 获取安全的用户排序字段.
     *
     * @return  白名单内的用户字段，非法值回退为 ID
     */
    public String getSortField() {
        return ALLOWED_SORT_FIELDS.contains(sortField) ? sortField : DEFAULT_SORT_FIELD;
    }

    public Date getDateFrom() {
        return DateUtils.beginOfFirstDay(searchDate);
    }

    public Date getDateTo() {
        return DateUtils.endOfLastDay(searchDate);
    }

}