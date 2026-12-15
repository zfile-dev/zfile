package im.zhaojun.zfile.core.model.request;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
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

    public static final int ADMIN_MAX_LIMIT = 1000;

    @Schema(title = "页码", minimum = "1", defaultValue = "1")
    private Integer page = 1;

    @Schema(title = "每页条数", minimum = "1", defaultValue = "10")
    private Integer limit = 10;

    public void validatePagination() {
        validatePagination(DEFAULT_MAX_LIMIT);
    }

    /**
     * 仅分页查询校验。省略参数时保留字段初值，显式传空时绑定为 null，须报错。
     */
    public void validatePagination(int maxLimit) {
        if (page == null || page < 1) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "页码必须大于 0");
        }
        if (limit == null || limit < 1 || limit > maxLimit) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "每页条数必须在 1 到 " + maxLimit + " 之间");
        }
    }

}