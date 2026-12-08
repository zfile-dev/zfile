package im.zhaojun.zfile.core.util;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.baomidou.mybatisplus.annotation.IEnum;
import com.baomidou.mybatisplus.core.toolkit.StringUtils;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 枚举线上值与枚举常量之间的转换。请求参数、请求体和系统配置存储值共用同一套取值规则：实现 {@link IEnum}
 * 的枚举取 {@code getValue()}，否则取 {@link EnumValue} 标注字段的 getter（boolean 字段用 is 前缀），
 * 取值的字符串形式即线上值；两者都没有的枚举不能转换。
 *
 * @author zhaojun
 */
public final class EnumConvertUtils {

    private static final Map<Class<?>, EnumValues> ENUM_VALUES = new ConcurrentHashMap<>();

    private EnumConvertUtils() {
    }

    /**
     * 获取枚举线上值到枚举常量的映射.
     *
     * @param   enumType
     *          枚举类型
     * @return  线上值到枚举常量的只读映射
     * @throws  IllegalArgumentException
     *          类型不是枚举，或既未实现 IEnum 也没有 @EnumValue 字段
     * @throws  IllegalStateException
     *          @EnumValue 字段没有对应 getter，或调用取值方法失败
     */
    @SuppressWarnings("unchecked")
    public static <T extends Enum<?>> Map<String, T> valuesOf(Class<T> enumType) {
        return (Map<String, T>) enumValues(enumType).byValue();
    }

    /**
     * 按线上值查找枚举常量.
     *
     * @param   enumType
     *          枚举类型
     * @param   value
     *          线上值
     * @return  对应的枚举常量；value 为 null 或没有对应常量时返回 null
     * @throws  IllegalArgumentException
     *          同 {@link #valuesOf(Class)}
     * @throws  IllegalStateException
     *          同 {@link #valuesOf(Class)}
     */
    public static Enum<?> convertStrToEnum(Class<?> enumType, String value) {
        Map<String, Enum<?>> byValue = enumValues(enumType).byValue();
        return value == null ? null : byValue.get(value);
    }

    /**
     * 获取枚举常量的线上值.
     *
     * @param   enumObj
     *          枚举常量
     * @return  线上值
     * @throws  IllegalArgumentException
     *          同 {@link #valuesOf(Class)}
     * @throws  IllegalStateException
     *          同 {@link #valuesOf(Class)}
     */
    public static String convertEnumToStr(Enum<?> enumObj) {
        return enumValues(enumObj.getDeclaringClass()).byConstant().get(enumObj);
    }

    private static EnumValues enumValues(Class<?> enumType) {
        return ENUM_VALUES.computeIfAbsent(enumType, EnumConvertUtils::resolveEnumValues);
    }

    private static EnumValues resolveEnumValues(Class<?> enumType) {
        if (!enumType.isEnum()) {
            throw new IllegalArgumentException(String.format("类:%s 不是枚举", enumType.getName()));
        }
        Method valueMethod = valueMethod(enumType);
        // 非 public 枚举（如嵌套在其他类中的包级枚举）的 public 取值方法也需要能从本类调用。
        valueMethod.setAccessible(true);
        Map<String, Enum<?>> byValue = new HashMap<>();
        Map<Enum<?>, String> byConstant = new HashMap<>();
        for (Object constant : enumType.getEnumConstants()) {
            Enum<?> enumConstant = (Enum<?>) constant;
            String value = invokeValueMethod(valueMethod, enumConstant);
            byValue.put(value, enumConstant);
            byConstant.put(enumConstant, value);
        }
        return new EnumValues(Map.copyOf(byValue), Map.copyOf(byConstant));
    }

    private static Method valueMethod(Class<?> enumType) {
        if (IEnum.class.isAssignableFrom(enumType)) {
            try {
                return enumType.getMethod("getValue");
            } catch (NoSuchMethodException e) {
                throw new IllegalStateException(String.format("类:%s 找不到 getValue方法", enumType.getName()), e);
            }
        }
        Field field = Arrays.stream(enumType.getDeclaredFields())
                .filter(declaredField -> declaredField.isAnnotationPresent(EnumValue.class))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        String.format("类:%s 找不到 EnumValue注解", enumType.getName())));
        String fieldName = field.getName();
        String methodName = StringUtils.concatCapitalize(boolean.class.equals(field.getType()) ? "is" : "get", fieldName);
        try {
            return enumType.getDeclaredMethod(methodName);
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(String.format("类:%s 的 EnumValue 字段 %s 找不到取值方法 %s",
                    enumType.getName(), fieldName, methodName), e);
        }
    }

    private static String invokeValueMethod(Method valueMethod, Enum<?> enumConstant) {
        try {
            return valueMethod.invoke(enumConstant).toString();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(String.format("获取枚举 %s.%s 的值失败",
                    enumConstant.getDeclaringClass().getName(), enumConstant.name()), e);
        }
    }

    private record EnumValues(Map<String, Enum<?>> byValue, Map<Enum<?>, String> byConstant) {

    }

}