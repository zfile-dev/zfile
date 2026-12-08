package im.zhaojun.zfile.core.config.spring;

import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.exc.InvalidFormatException;
import tools.jackson.databind.module.SimpleModule;
import im.zhaojun.zfile.module.user.model.enums.LoginLogModeEnum;
import lombok.Data;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("JacksonEnumDeserializer 请求体枚举反序列化")
class JacksonEnumDeserializerTest {

    @SuppressWarnings({"unchecked", "rawtypes"})
    private final ObjectMapper objectMapper = JsonMapper.builderWithJackson2Defaults().addModule(
            new SimpleModule().addDeserializer((Class) Enum.class, (ValueDeserializer) new JacksonEnumDeserializer())).build();

    @Test
    @DisplayName("按枚举取值字段匹配")
    void deserialize_matchingValue_returnsEnum() throws Exception {
        Holder holder = objectMapper.readValue("{\"mode\":\"ignoreSuccessPwd\"}", Holder.class);

        assertEquals(LoginLogModeEnum.IGNORE_SUCCESS_PWD, holder.getMode());
    }

    @Test
    @DisplayName("空字符串视为未传值")
    void deserialize_emptyString_returnsNull() throws Exception {
        Holder holder = objectMapper.readValue("{\"mode\":\"\"}", Holder.class);

        assertNull(holder.getMode());
    }

    @Test
    @DisplayName("无法匹配的取值报错")
    void deserialize_unknownValue_throws() {
        assertThrows(InvalidFormatException.class,
                () -> objectMapper.readValue("{\"mode\":\"unknown\"}", Holder.class));
    }

    @Data
    static class Holder {

        private LoginLogModeEnum mode;

    }

}