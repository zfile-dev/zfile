package im.zhaojun.zfile.core.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 通用分页请求对象，可继承该类增加业务字段.
 *
 * @author zhaojun
 */
@Data
public class PaginationRequest {

    public static final int DEFAULT_MAX_LIMIT = 100;

    @Schema(title = "分页页数")
    private Integer page = 1;

    @Schema(title = "每页条数")
    private Integer limit = 10;

    /**
     * 列表查询的分页规整：页码缺省或小于 1 时取 1，每页条数缺省或小于 1 时取 10、大于 100 时取 100。
     */
    protected void normalizePagination() {
        normalizePagination(DEFAULT_MAX_LIMIT);
    }

    protected void normalizePagination(int maxLimit) {
        if (page == null || page < 1) {
            page = 1;
        }
        if (limit == null || limit < 1) {
            limit = 10;
        }
        if (limit > maxLimit) {
            limit = maxLimit;
        }
    }

}