package im.zhaojun.zfile.module.link.model.request;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("ShortLinkListRequest 默认值规整")
class ShortLinkListRequestTest {

    @ParameterizedTest(name = "status={0} -> status={1}")
    @CsvSource(value = {
            "null,all",
            "'',all",
            "'  ',all",
            "expired,expired",
            "ALL,ALL"
    }, nullValues = "null")
    @DisplayName("状态缺省时为 all，其他值保持原样")
    void handleDefaultValue(String status, String expectedStatus) {
        ShortLinkListRequest request = new ShortLinkListRequest();
        request.setStatus(status);

        request.handleDefaultValue();

        assertEquals(expectedStatus, request.getStatus());
    }

}