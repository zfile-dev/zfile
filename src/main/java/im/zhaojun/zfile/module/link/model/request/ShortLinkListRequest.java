package im.zhaojun.zfile.module.link.model.request;

import cn.hutool.core.util.StrUtil;
import im.zhaojun.zfile.core.model.request.PaginationRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.springframework.format.annotation.DateTimeFormat;

import java.util.Date;

/**
 * 当前用户短链列表分页请求对象.
 *
 * @author zhaojun
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "当前用户短链列表分页请求")
public class ShortLinkListRequest extends PaginationRequest {

    @Schema(title = "搜索关键词")
    private String keyword;

    @Schema(title = "短链状态", allowableValues = {"all", "active", "expired"})
    private String status;

    @Schema(title = "存储源 key")
    private String storageKey;

    @Schema(title = "创建时间起始", example = "2024-01-01 00:00:00")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private Date createDateStart;

    @Schema(title = "创建时间结束", example = "2024-01-31 23:59:59")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private Date createDateEnd;

    public void handleDefaultValue() {
        normalizePagination();
        if (StrUtil.isBlank(status)) {
            status = "all";
        }
    }

}