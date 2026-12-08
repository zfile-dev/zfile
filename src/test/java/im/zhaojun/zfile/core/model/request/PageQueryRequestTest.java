package im.zhaojun.zfile.core.model.request;

import im.zhaojun.zfile.module.favorite.model.request.FavoriteListRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@link PageQueryRequest} 排序字段安全测试.
 *
 * @author zhaojun
 */
@DisplayName("分页请求排序字段安全")
class PageQueryRequestTest {

    private static final String INJECTION_ORDER_BY =
            "id,(json_extract(json_object(),(select(sqlite_version()))))";

    @ParameterizedTest(name = "{0} 非法排序字段回退为 {2}")
    @MethodSource("requestCases")
    @DisplayName("非法排序字段不得进入 OrderItem")
    void getOrderItem_injectionField_shouldUseTrustedDefault(String name,
                                                             PageQueryRequest request,
                                                             String expectedDefault,
                                                             String allowedField) {
        request.setOrderBy(INJECTION_ORDER_BY);

        assertEquals(expectedDefault, request.getOrderBy());
        assertEquals(expectedDefault, request.getOrderItem().getColumn());
    }

    @ParameterizedTest(name = "{0} 允许排序字段 {3}")
    @MethodSource("requestCases")
    @DisplayName("白名单排序字段应保留")
    void getOrderItem_allowedField_shouldKeepOriginal(String name,
                                                      PageQueryRequest request,
                                                      String expectedDefault,
                                                      String allowedField) {
        request.setOrderBy(allowedField);

        assertEquals(allowedField, request.getOrderBy());
        assertEquals(allowedField, request.getOrderItem().getColumn());
    }

    private static Stream<Arguments> requestCases() {
        return Stream.of(
                Arguments.of("通用分页", new PageQueryRequest(), "create_date", "create_date"),
                Arguments.of("收藏列表", new FavoriteListRequest(), "create_time", "file_name")
        );
    }

}