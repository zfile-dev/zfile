package im.zhaojun.zfile.core.config.spring;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.baomidou.mybatisplus.annotation.IEnum;
import im.zhaojun.zfile.core.exception.core.SystemException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.convert.support.DefaultConversionService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("字符串到枚举转换器工厂")
class StringToEnumConverterFactoryTest {

    private final StringToEnumConverterFactory factory = new StringToEnumConverterFactory();

    @Test
    @DisplayName("实现 IEnum 的枚举按 getValue 的字符串形式转换，而不是按常量名")
    void convert_iEnumUsesValue() {
        assertSame(Level.HIGH, factory.getConverter(Level.class).convert("30"));
        assertSame(Level.LOW, factory.getConverter(Level.class).convert("10"));
        assertThrows(SystemException.class, () -> factory.getConverter(Level.class).convert("HIGH"));
    }

    @Test
    @DisplayName("带 @EnumValue 的枚举按注解字段的 getter 转换")
    void convert_enumValueAnnotationUsesGetter() {
        assertSame(Mode.READ_ONLY, factory.getConverter(Mode.class).convert("ro"));
        assertSame(Mode.READ_WRITE, factory.getConverter(Mode.class).convert("rw"));
    }

    @Test
    @DisplayName("@EnumValue 标注 boolean 字段时使用 is 前缀 getter")
    void convert_booleanEnumValueUsesIsGetter() {
        assertSame(Switch.ON, factory.getConverter(Switch.class).convert("true"));
        assertSame(Switch.OFF, factory.getConverter(Switch.class).convert("false"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"RO", " ro", "ro ", "", "  ", "missing"})
    @DisplayName("大小写不同、带空白、空白或未知字符串抛出系统异常并带上原字符串")
    void convert_unmatchedSourceThrows(String source) {
        SystemException exception = assertThrows(SystemException.class,
                () -> factory.getConverter(Mode.class).convert(source));

        assertEquals("该字符串找不到对应的枚举对象 字符串:" + source, exception.getMessage());
    }

    @Test
    @DisplayName("没有取值来源的枚举拒绝创建转换器")
    void getConverter_enumWithoutValueSourceThrows() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> factory.getConverter(Plain.class));

        assertEquals("类:" + Plain.class.getName() + " 找不到 EnumValue注解", exception.getMessage());
    }

    @Test
    @DisplayName("@EnumValue 字段没有对应 getter 时创建转换器即报错并指明枚举类与字段")
    void getConverter_enumValueWithoutGetterFailsFast() {
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> factory.getConverter(NoGetter.class));

        assertEquals("类:" + NoGetter.class.getName() + " 的 EnumValue 字段 code 找不到取值方法 getCode",
                exception.getMessage());
        assertInstanceOf(NoSuchMethodException.class, exception.getCause());
    }

    @Test
    @DisplayName("同一枚举类型复用同一个转换器")
    void getConverter_cachesPerType() {
        assertSame(factory.getConverter(Mode.class), factory.getConverter(Mode.class));
    }

    @Test
    @DisplayName("注册到 ConversionService 后可把字符串转换为枚举")
    void conversionService_convertsStringToEnum() {
        DefaultConversionService conversionService = new DefaultConversionService();
        conversionService.addConverterFactory(factory);

        assertSame(Level.MID, conversionService.convert("20", Level.class));
        assertSame(Mode.READ_WRITE, conversionService.convert("rw", Mode.class));
    }

    enum Level implements IEnum<Integer> {

        LOW(10),
        MID(20),
        HIGH(30);

        private final int value;

        Level(int value) {
            this.value = value;
        }

        @Override
        public Integer getValue() {
            return value;
        }

    }

    enum Mode {

        READ_ONLY("ro"),
        READ_WRITE("rw");

        @EnumValue
        private final String code;

        Mode(String code) {
            this.code = code;
        }

        public String getCode() {
            return code;
        }

    }

    enum Switch {

        ON(true),
        OFF(false);

        @EnumValue
        private final boolean active;

        Switch(boolean active) {
            this.active = active;
        }

        public boolean isActive() {
            return active;
        }

    }

    enum NoGetter {

        A("a");

        @EnumValue
        private final String code;

        NoGetter(String code) {
            this.code = code;
        }

    }

    enum Plain {

        A,

        B

    }

}