package im.zhaojun.zfile.core.config.spring;

import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.BeanProperty;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.exc.InvalidFormatException;
import im.zhaojun.zfile.core.util.EnumConvertUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import lombok.Setter;
import org.springframework.boot.jackson.JacksonComponent;

/**
 * Jackson 枚举反序列化器，按 {@link EnumConvertUtils} 的线上值规则把请求体中的值转换为枚举.
 *
 * @author zhaojun
 */
@Setter
@JacksonComponent
public class JacksonEnumDeserializer extends ValueDeserializer<Enum<?>> {

    private Class<?> clazz;

    /**
     * 将请求值反序列化为当前上下文中的枚举类型。
     *
     * @param   jsonParser
     *          JSON 解析器
     * @param   ctx
     *          反序列化上下文
     *
     * @return  反序列化后的枚举值；空字符串视为未传值，返回 null
     * @throws  JacksonException
     *          读取 JSON 失败，或非空字符串不对应任何枚举值时抛出 {@link InvalidFormatException}
     */
    @Override
    public Enum<?> deserialize(JsonParser jsonParser, DeserializationContext ctx) throws JacksonException {
        String text = jsonParser.getText();
        if (StringUtils.isEmpty(text)) {
            return null;
        }
        Enum<?> value = EnumConvertUtils.convertStrToEnum(clazz, text);
        if (value == null) {
            throw InvalidFormatException.from(jsonParser, "无效的枚举值", text, clazz);
        }
        return value;
    }

    /**
     * 为属性声明的枚举类型创建对应反序列化器。
     *
     * @param   ctx
     *          反序列化上下文
     * @param   property
     *          当前属性
     *
     * @return  绑定枚举类型后的反序列化器
     */
    @Override
    public ValueDeserializer<Enum<?>> createContextual(DeserializationContext ctx, BeanProperty property) {
        Class<?> rawCls = ctx.getContextualType().getRawClass();
        JacksonEnumDeserializer converter = new JacksonEnumDeserializer();
        converter.setClazz(rawCls);
        return converter;
    }

}