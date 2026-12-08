package im.zhaojun.zfile.module.config.model.enums;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import im.zhaojun.zfile.module.config.model.request.UpdateSiteSettingRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@link HeaderLayoutEnum} 请求解析测试。
 *
 * @author zhaojun
 */
@DisplayName("HeaderLayoutEnum 请求解析")
class HeaderLayoutEnumTest {

    private final ObjectMapper objectMapper = JsonMapper.builderWithJackson2Defaults().build();

    @ParameterizedTest
    @EnumSource(HeaderLayoutEnum.class)
    @DisplayName("请求中的页头布局按取值解析")
    void fromValue_knownValue_shouldParse(HeaderLayoutEnum layout) throws Exception {
        UpdateSiteSettingRequest request = objectMapper.readValue(
                "{\"headerLayout\":\"" + layout.getValue() + "\"}", UpdateSiteSettingRequest.class);

        assertEquals(layout, request.getHeaderLayout());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "other", "A", "C"})
    @DisplayName("请求中显式传入未知的页头布局时拒绝")
    void fromValue_unknownValue_shouldReject(String value) {
        assertThrows(JacksonException.class, () -> objectMapper.readValue(
                "{\"headerLayout\":\"" + value + "\"}", UpdateSiteSettingRequest.class));
    }

}