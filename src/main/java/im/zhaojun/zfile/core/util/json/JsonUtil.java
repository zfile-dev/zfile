package im.zhaojun.zfile.core.util.json;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.exception.core.SystemException;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Map;

/**
 * JSON 工具类，基于 Jackson 实现
 *
 * @author zhaojun
 */
@Slf4j
public class JsonUtil {

    private static final ObjectMapper MAPPER;

    private static final ObjectMapper PRETTY_MAPPER;

    static {
        // 忽略未知属性，并启用大小写不敏感的属性映射。
        MAPPER = JsonMapper.builderWithJackson2Defaults()
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
                .configure(MapperFeature.ACCEPT_CASE_INSENSITIVE_PROPERTIES, true)
                .build();

        PRETTY_MAPPER = JsonMapper.builderWithJackson2Defaults()
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
                .configure(SerializationFeature.INDENT_OUTPUT, true)
                .build();
    }

    /**
     * 对象转 JSON 字符串
     */
    public static String toJson(Object obj) {
        if (obj == null) {
            return null;
        }
        try {
            return MAPPER.writeValueAsString(obj);
        } catch (JacksonException e) {
            throw new RuntimeException("JSON 序列化失败", e);
        }
    }

    /**
     * 对象转 JSON 字符串（格式化）
     */
    public static String toPrettyJson(Object obj) {
        if (obj == null) {
            return null;
        }
        try {
            return PRETTY_MAPPER.writeValueAsString(obj);
        } catch (JacksonException e) {
            throw new RuntimeException("JSON 序列化失败", e);
        }
    }

    /**
     * JSON 字符串转对象
     */
    public static <T> T parseObject(String json, Class<T> clazz) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        try {
            return MAPPER.readValue(json, clazz);
        } catch (JacksonException e) {
            throw new RuntimeException("JSON 反序列化失败", e);
        }
    }

    /**
     * JSON 字符串转对象，为空时抛异常（必须有响应体的外部 API 解析场景）.
     *
     * @param   json
     *          JSON 字符串
     * @param   clazz
     *          目标类型
     * @return  非 null 的对象
     */
    public static <T> T parseObjectRequired(String json, Class<T> clazz) {
        T obj = parseObject(json, clazz);
        if (obj == null) {
            throw new SystemException("解析外部响应失败：响应体为空");
        }
        return obj;
    }

    /**
     * JSON 字符串转 List
     */
    public static <T> List<T> parseArray(String json, Class<T> clazz) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        try {
            return MAPPER.readValue(json, MAPPER.getTypeFactory().constructCollectionType(List.class, clazz));
        } catch (JacksonException e) {
            throw new RuntimeException("JSON 反序列化失败", e);
        }
    }

    /**
     * JSON 字符串转泛型对象
     */
    public static <T> T parseObject(String json, TypeReference<T> typeRef) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        try {
            return MAPPER.readValue(json, typeRef);
        } catch (JacksonException e) {
            throw new RuntimeException("JSON 反序列化失败", e);
        }
    }

    /**
     * JSON 字符串转 JsonNode
     */
    public static JsonNode parseNode(String json) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        try {
            return MAPPER.readTree(json);
        } catch (JacksonException e) {
            throw new RuntimeException("JSON 解析失败", e);
        }
    }

    /**
     * JSON 字符串转 ObjectNode
     */
    public static ObjectNode parseObjectNode(String json) {
        JsonNode node = parseNode(json);
        if (node == null) {
            return null;
        }
        if (node.isObject()) {
            return (ObjectNode) node;
        }
        throw new RuntimeException("JSON 不是对象类型");
    }

    /**
     * JSON 字符串转 ObjectNode，为空或非对象时抛异常.
     *
     * <p>用于必须有合法响应体的外部 API 解析场景，避免后续链式 {@code get/has} 触发 NPE.
     *
     * @param   json
     *          JSON 字符串
     * @return  非 null 的 ObjectNode
     */
    public static ObjectNode parseObjectNodeRequired(String json) {
        ObjectNode node = parseObjectNode(json);
        if (node == null) {
            throw new SystemException("解析外部响应失败：响应体为空或非 JSON 对象");
        }
        return node;
    }

    /**
     * JSON 字符串转 ArrayNode
     */
    public static ArrayNode parseArrayNode(String json) {
        JsonNode node = parseNode(json);
        if (node == null) {
            return null;
        }
        if (node.isArray()) {
            return (ArrayNode) node;
        }
        throw new RuntimeException("JSON 不是数组类型");
    }

    /**
     * 将 JsonNode 转换为指定类型。
     */
    public static <T> T treeToValue(JsonNode node, Class<T> clazz) {
        if (node == null) {
            return null;
        }
        try {
            return MAPPER.treeToValue(node, clazz);
        } catch (JacksonException e) {
            throw new RuntimeException("JsonNode 转对象失败", e);
        }
    }

    /**
     * 对象转换为指定类型
     */
    public static <T> T convertValue(Object fromValue, Class<T> toValueType) {
        return MAPPER.convertValue(fromValue, toValueType);
    }

    /**
     * 创建空 ObjectNode
     */
    public static ObjectNode createObject() {
        return MAPPER.createObjectNode();
    }

    /**
     * 创建空 ArrayNode
     */
    public static ArrayNode createArray() {
        return MAPPER.createArrayNode();
    }

    /**
     * 任意对象转 JsonNode
     */
    public static JsonNode toJsonNode(Object obj) {
        return MAPPER.valueToTree(obj);
    }

    /**
     * 按点分路径取值，规则见 {@link #getByPath(JsonNode, String)}
     */
    public static Object getByPath(String json, String path) {
        JsonNode node = parseNode(json);
        return getByPath(node, path);
    }

    /**
     * 按点分路径从 JsonNode 取值，支持 $.a.b 或 a.b 格式；只逐级查找对象字段，不支持数组下标等 JSONPath 语法，
     * 路径经过数组时返回 null
     */
    public static Object getByPath(JsonNode node, String path) {
        if (node == null || path == null || path.isEmpty()) {
            return null;
        }
        // 移除开头的 $. 或 $
        if (path.startsWith("$.")) {
            path = path.substring(2);
        } else if (path.startsWith("$")) {
            path = path.substring(1);
        }

        String[] parts = path.split("\\.");
        for (String part : parts) {
            if (node == null || node.isNull() || node.isMissingNode()) {
                return null;
            }
            node = node.get(part);
        }

        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        if (node.isTextual()) {
            return node.asText();
        }
        if (node.isNumber()) {
            return node.numberValue();
        }
        if (node.isBoolean()) {
            return node.asBoolean();
        }
        return node;
    }

}