package im.zhaojun.zfile.core.config.jackson;

import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.SerializationContext;



/**
 * 将保存 JSON 文本的 String 字段原样写入响应, 输出为 JSON 对象/数组而不是带引号的字符串.
 *
 * @author zhaojun
 */
public class JSONStringSerializer extends ValueSerializer<String> {

    @Override
    public void serialize(String value, JsonGenerator gen, SerializationContext serializers) throws JacksonException {
        gen.writeRawValue(value);
    }

}