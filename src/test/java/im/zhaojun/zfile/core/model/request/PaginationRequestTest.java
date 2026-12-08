package im.zhaojun.zfile.core.model.request;

import im.zhaojun.zfile.module.link.model.request.QueryDownloadLogRequest;
import im.zhaojun.zfile.module.link.model.request.QueryLoginLogRequest;
import im.zhaojun.zfile.module.link.model.request.QueryShortLinkLogRequest;
import im.zhaojun.zfile.module.link.model.request.ShortLinkListRequest;
import im.zhaojun.zfile.module.share.model.request.ShareLinkListRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.BeanWrapperImpl;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * {@link PaginationRequest} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("PaginationRequest 分页参数")
class PaginationRequestTest {

    @ParameterizedTest(name = "page={0}, limit={1} -> page={2}, limit={3}")
    @CsvSource(value = {
            "null,null,1,10",
            "0,0,1,10",
            "-3,-1,1,10",
            "2,20,2,20",
            "5,100,5,100",
            "5,101,5,100"
    }, nullValues = "null")
    @DisplayName("页码与每页条数缺省或越界时回到约定范围")
    void normalizePagination(Integer page, Integer limit, int expectedPage, int expectedLimit) {
        PaginationRequest request = new PaginationRequest();
        request.setPage(page);
        request.setLimit(limit);

        request.normalizePagination();

        assertEquals(expectedPage, request.getPage());
        assertEquals(expectedLimit, request.getLimit());
    }

    @ParameterizedTest(name = "{0} 不暴露排序参数")
    @MethodSource("requestsWithoutDynamicSorting")
    @DisplayName("无动态排序的列表请求不接受外部排序字段")
    void request_withoutDynamicSorting_shouldNotExposeOrderProperties(String name, PaginationRequest request) {
        BeanWrapper beanWrapper = new BeanWrapperImpl(request);

        assertFalse(beanWrapper.isWritableProperty("orderBy"));
        assertFalse(beanWrapper.isWritableProperty("orderDirection"));
    }

    private static Stream<Arguments> requestsWithoutDynamicSorting() {
        return Stream.of(
                Arguments.of("管理员短链", new QueryShortLinkLogRequest()),
                Arguments.of("用户短链", new ShortLinkListRequest()),
                Arguments.of("下载日志", new QueryDownloadLogRequest()),
                Arguments.of("登录日志", new QueryLoginLogRequest()),
                Arguments.of("分享列表", new ShareLinkListRequest())
        );
    }

}