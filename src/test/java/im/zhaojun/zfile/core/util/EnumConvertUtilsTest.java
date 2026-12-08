package im.zhaojun.zfile.core.util;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@link EnumConvertUtils} 单元测试。各类取值来源的解析规则由 StringToEnumConverterFactoryTest 覆盖。
 *
 * @author zhaojun
 */
@DisplayName("EnumConvertUtils 枚举线上值转换")
class EnumConvertUtilsTest {

    @Test
    @DisplayName("非字符串取值字段按字符串形式匹配和输出")
    void nonStringValue_usesStringForm() {
        assertSame(Status.ACTIVE, EnumConvertUtils.convertStrToEnum(Status.class, "1"));
        assertEquals("2", EnumConvertUtils.convertEnumToStr(Status.DISABLED));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "3", "ACTIVE"})
    @DisplayName("null 或没有对应常量的线上值返回 null")
    void convertStrToEnum_unmatched_returnsNull(String value) {
        assertNull(EnumConvertUtils.convertStrToEnum(Status.class, value));
    }

    @Test
    @DisplayName("带常量体的枚举常量按其声明枚举的取值字段输出")
    void convertEnumToStr_constantWithBody_usesDeclaringEnum() {
        assertEquals("custom", EnumConvertUtils.convertEnumToStr(WithBody.CUSTOM));
    }

    @ParameterizedTest
    @ValueSource(classes = {String.class, JsonValueOnly.class})
    @DisplayName("非枚举或没有 IEnum/@EnumValue 取值来源的类型拒绝转换")
    void convertStrToEnum_unsupportedType_throws(Class<?> type) {
        assertThrows(IllegalArgumentException.class, () -> EnumConvertUtils.convertStrToEnum(type, "a"));
    }

    enum Status {

        ACTIVE(1),
        DISABLED(2);

        @EnumValue
        private final Integer code;

        Status(Integer code) {
            this.code = code;
        }

        public Integer getCode() {
            return code;
        }

    }

    enum WithBody {

        CUSTOM("custom") {
            @Override
            public String toString() {
                return "body";
            }
        };

        @EnumValue
        private final String value;

        WithBody(String value) {
            this.value = value;
        }

        public String getValue() {
            return value;
        }

    }

    enum JsonValueOnly {

        A("a");

        @JsonValue
        private final String value;

        JsonValueOnly(String value) {
            this.value = value;
        }

        public String getValue() {
            return value;
        }

    }

}