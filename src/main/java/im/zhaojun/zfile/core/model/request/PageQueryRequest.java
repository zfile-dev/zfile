package im.zhaojun.zfile.core.model.request;

import com.baomidou.mybatisplus.core.metadata.OrderItem;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.Objects;
import java.util.Set;

/**
 * 通用分页排序请求对象，排序字段限定在白名单内，子类可覆盖允许的排序字段和默认排序字段.
 *
 * @author zhaojun
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class PageQueryRequest extends PaginationRequest {

    private static final String DEFAULT_ORDER_BY = "create_date";

    private static final Set<String> DEFAULT_ALLOWED_ORDER_FIELDS = Set.of(DEFAULT_ORDER_BY);

    @Schema(title = "排序字段")
    private String orderBy = DEFAULT_ORDER_BY;

    @Schema(title = "排序顺序")
    private String orderDirection = "desc";

    /**
     * 获取当前请求允许使用的安全排序字段.
     *
     * @return  白名单内的排序字段，非法值回退为当前请求默认字段
     */
    public String getOrderBy() {
        return orderBy != null && getAllowedOrderFields().contains(orderBy) ? orderBy : getDefaultOrderBy();
    }

    /**
     * 构建安全的分页排序项.
     *
     * @return  仅包含白名单列的排序项
     */
    public OrderItem getOrderItem() {
        boolean asc = Objects.equals(orderDirection, "asc");
        return asc ? OrderItem.asc(getOrderBy()) : OrderItem.desc(getOrderBy());
    }

    /**
     * 获取允许参与 SQL 排序的字段白名单，避免客户端传入任意字段造成 SQL 注入.
     * 子类应根据实际查询表覆盖此方法.
     *
     * @return  允许排序的字段
     */
    protected Set<String> getAllowedOrderFields() {
        return DEFAULT_ALLOWED_ORDER_FIELDS;
    }

    protected String getDefaultOrderBy() {
        return DEFAULT_ORDER_BY;
    }

}