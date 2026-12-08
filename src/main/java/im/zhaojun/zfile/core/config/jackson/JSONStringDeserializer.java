package im.zhaojun.zfile.core.config.jackson;

import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.JsonNode;

/**
 * 将请求中的任意 JSON 节点 (对象/数组等) 读取为其 JSON 文本, 存入 String 字段.
 *
 * @author zhaojun
 */
public class JSONStringDeserializer extends ValueDeserializer<String> {

    @Override
    public String deserialize(JsonParser p, DeserializationContext context) throws JacksonException {
        JsonNode node = p.readValueAsTree();
        return node.toString();
    }

}