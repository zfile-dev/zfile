package im.zhaojun.zfile.core.config.spring;

import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.util.EnumConvertUtils;
import org.springframework.core.convert.converter.Converter;
import org.springframework.core.convert.converter.ConverterFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 按 {@link EnumConvertUtils} 的线上值规则把请求参数字符串转换为枚举.
 *
 * @author zhaojun
 */
public class StringToEnumConverterFactory implements ConverterFactory<String, Enum<?>> {

    private static final Map<Class<?>, Converter<String, ? extends Enum<?>>> CONVERTER_MAP = new ConcurrentHashMap<>();

    @Override
    @SuppressWarnings("unchecked")
    public <T extends Enum<?>> Converter<String, T> getConverter(Class<T> targetType) {
        return (Converter<String, T>) CONVERTER_MAP.computeIfAbsent(targetType,
                type -> new StringToEnumConverter<>(targetType));
    }

    static class StringToEnumConverter<T extends Enum<?>> implements Converter<String, T> {

        private final Map<String, T> enumMap;

        StringToEnumConverter(Class<T> enumType) {
            this.enumMap = EnumConvertUtils.valuesOf(enumType);
        }

        @Override
        public T convert(String source) {
            T t = enumMap.get(source);
            if (t == null) {
                throw new SystemException("该字符串找不到对应的枚举对象 字符串:" + source);
            }
            return t;
        }

    }

}