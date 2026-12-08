package im.zhaojun.zfile.module.favorite.model.request;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@link FavoriteListRequest#handleDefaultValue()} 单元测试。排序列白名单由
 * {@code PageQueryRequestSortSecurityTest} 覆盖。
 *
 * @author zhaojun
 */
@DisplayName("FavoriteListRequest 默认值")
class FavoriteListRequestTest {

    @ParameterizedTest(name = "[{index}] {0} -> {1}")
    @CsvSource(value = {
            "asc, asc",
            "'DESC; DROP', desc",
            "NIL, desc"
    }, nullValues = "NIL")
    @DisplayName("排序方向仅保留 asc，其余归一化为 desc")
    void handleDefaultValue_orderDirection_normalizedToAscOrDesc(String orderDirection, String expected) {
        FavoriteListRequest request = new FavoriteListRequest();
        request.setOrderBy("file_name");
        request.setOrderDirection(orderDirection);

        request.handleDefaultValue();

        assertEquals(expected, request.getOrderDirection());
    }

}