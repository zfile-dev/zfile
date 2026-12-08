package im.zhaojun.zfile.core.util.json;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.exception.core.SystemException;
import lombok.Data;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * JsonUtil 工具类测试
 *
 * @author zhaojun
 */
@DisplayName("JsonUtil 工具类测试")
class JsonUtilTest {

    @Data
    static class User {

        private String name;

        private Integer age;

        private String email;

    }

    @Data
    static class CaseInsensitiveUser {

        private String userName;

        private Integer userAge;

    }

    @Nested
    @DisplayName("toJson 序列化测试")
    class ToJsonTest {

        @Test
        @DisplayName("null 值返回 null")
        void testSerializeNull() {
            assertNull(JsonUtil.toJson(null));
        }

        @Test
        @DisplayName("toPrettyJson null 值返回 null")
        void testPrettyNull() {
            assertNull(JsonUtil.toPrettyJson(null));
        }

    }

    @Nested
    @DisplayName("parseObject 反序列化测试")
    class ParseObjectTest {

        @Test
        @DisplayName("大小写不敏感属性匹配")
        void testCaseInsensitiveProperties() {
            String json = "{\"USERNAME\":\"王五\",\"USERAGE\":28}";

            CaseInsensitiveUser user = JsonUtil.parseObject(json, CaseInsensitiveUser.class);

            assertNotNull(user);
            assertEquals("王五", user.getUserName());
            assertEquals(28, user.getUserAge());
        }

        @Test
        @DisplayName("忽略未知属性")
        void testIgnoreUnknownProperties() {
            String json = "{\"name\":\"赵六\",\"age\":35,\"unknownField\":\"ignored\"}";

            User user = JsonUtil.parseObject(json, User.class);

            assertNotNull(user);
            assertEquals("赵六", user.getName());
            assertEquals(35, user.getAge());
        }

        @Test
        @DisplayName("null 或空字符串返回 null")
        void testParseNull() {
            assertNull(JsonUtil.parseObject(null, User.class));
            assertNull(JsonUtil.parseObject("", User.class));
        }

        @Test
        @DisplayName("无效 JSON 抛出异常")
        void testInvalidJson() {
            assertThrows(RuntimeException.class, () -> JsonUtil.parseObject("invalid json", User.class));
        }

    }

    @Nested
    @DisplayName("parseArray 解析数组测试")
    class ParseArrayTest {

        @Test
        @DisplayName("解析对象数组")
        void testParseArray() {
            String json = "[{\"name\":\"A\",\"age\":1},{\"name\":\"B\",\"age\":2}]";

            List<User> users = JsonUtil.parseArray(json, User.class);

            assertNotNull(users);
            assertEquals(2, users.size());
            assertEquals("A", users.get(0).getName());
            assertEquals("B", users.get(1).getName());
        }

        @Test
        @DisplayName("null 或空字符串返回 null")
        void testParseArrayNull() {
            assertNull(JsonUtil.parseArray(null, User.class));
            assertNull(JsonUtil.parseArray("", User.class));
        }

    }

    @Nested
    @DisplayName("parseObject TypeReference 泛型测试")
    class ParseObjectTypeRefTest {

        @Test
        @DisplayName("null 或空字符串返回 null")
        void testParseTypeRefNull() {
            assertNull(JsonUtil.parseObject(null, new TypeReference<Map<String, Object>>() {}));
            assertNull(JsonUtil.parseObject("", new TypeReference<Map<String, Object>>() {}));
        }

    }

    @Nested
    @DisplayName("parseNode 解析 JsonNode 测试")
    class ParseNodeTest {

        @Test
        @DisplayName("null 或空字符串返回 null")
        void testParseNodeNull() {
            assertNull(JsonUtil.parseNode(null));
            assertNull(JsonUtil.parseNode(""));
        }

    }

    @Nested
    @DisplayName("parseObjectNode 解析 ObjectNode 测试")
    class ParseObjectNodeTest {

        @Test
        @DisplayName("正常解析 ObjectNode")
        void testParseObjectNode() {
            String json = "{\"a\":1,\"b\":\"two\"}";

            ObjectNode node = JsonUtil.parseObjectNode(json);

            assertNotNull(node);
            assertEquals(1, node.get("a").asInt());
            assertEquals("two", node.get("b").asText());
        }

        @Test
        @DisplayName("数组类型 JSON 抛出异常")
        void testParseArrayAsObject() {
            assertThrows(RuntimeException.class, () -> JsonUtil.parseObjectNode("[1,2,3]"));
        }

        @Test
        @DisplayName("null 或空字符串返回 null")
        void testParseObjectNodeNull() {
            assertNull(JsonUtil.parseObjectNode(null));
            assertNull(JsonUtil.parseObjectNode(""));
        }

    }

    @Nested
    @DisplayName("parseObjectNodeRequired / parseObjectRequired 必需解析测试")
    class ParseRequiredTest {

        @Test
        @DisplayName("parseObjectNodeRequired 正常解析返回非 null 节点")
        void parseObjectNodeRequired_validJson() {
            String json = "{\"a\":1,\"b\":\"two\"}";

            ObjectNode node = JsonUtil.parseObjectNodeRequired(json);

            assertNotNull(node);
            assertEquals(1, node.get("a").asInt());
            assertEquals("two", node.get("b").asText());
        }

        @ParameterizedTest
        @NullAndEmptySource
        @DisplayName("parseObjectNodeRequired 入参为 null 或空字符串时抛出 SystemException")
        void parseObjectNodeRequired_nullOrEmptyInput(String json) {
            assertThrows(SystemException.class, () -> JsonUtil.parseObjectNodeRequired(json));
        }

        @Test
        @DisplayName("parseObjectRequired 正常解析返回非 null 对象")
        void parseObjectRequired_validJson() {
            String json = "{\"name\":\"李四\",\"age\":30,\"email\":\"lisi@example.com\"}";

            User user = JsonUtil.parseObjectRequired(json, User.class);

            assertNotNull(user);
            assertEquals("李四", user.getName());
            assertEquals(30, user.getAge());
            assertEquals("lisi@example.com", user.getEmail());
        }

        @ParameterizedTest
        @NullAndEmptySource
        @DisplayName("parseObjectRequired 入参为 null 或空字符串时抛出 SystemException")
        void parseObjectRequired_nullOrEmptyInput(String json) {
            assertThrows(SystemException.class, () -> JsonUtil.parseObjectRequired(json, User.class));
        }

    }

    @Nested
    @DisplayName("parseArrayNode 解析 ArrayNode 测试")
    class ParseArrayNodeTest {

        @Test
        @DisplayName("正常解析 ArrayNode")
        void testParseArrayNode() {
            String json = "[\"a\",\"b\",\"c\"]";

            ArrayNode node = JsonUtil.parseArrayNode(json);

            assertNotNull(node);
            assertEquals(3, node.size());
            assertEquals("a", node.get(0).asText());
        }

        @Test
        @DisplayName("对象类型 JSON 抛出异常")
        void testParseObjectAsArray() {
            assertThrows(RuntimeException.class, () -> JsonUtil.parseArrayNode("{\"key\":\"value\"}"));
        }

        @Test
        @DisplayName("null 或空字符串返回 null")
        void testParseArrayNodeNull() {
            assertNull(JsonUtil.parseArrayNode(null));
            assertNull(JsonUtil.parseArrayNode(""));
        }

    }

    @Nested
    @DisplayName("treeToValue JsonNode 转对象测试")
    class TreeToValueTest {

        @Test
        @DisplayName("null 节点返回 null")
        void testTreeToValueNull() {
            assertNull(JsonUtil.treeToValue(null, User.class));
        }

    }

    @Nested
    @DisplayName("getByPath 路径取值测试")
    class GetByPathTest {

        @Test
        @DisplayName("从 JSON 字符串按路径取值")
        void testGetByPathFromString() {
            String json = "{\"user\":{\"info\":{\"name\":\"deep\"}}}";

            Object result = JsonUtil.getByPath(json, "$.user.info.name");

            assertEquals("deep", result);
        }

        @Test
        @DisplayName("从 JsonNode 按路径取值")
        void testGetByPathFromNode() {
            String json = "{\"a\":{\"b\":{\"c\":100}}}";
            JsonNode node = JsonUtil.parseNode(json);

            Object result = JsonUtil.getByPath(node, "a.b.c");

            assertEquals(100, result);
        }

        @Test
        @DisplayName("路径以 $ 开头")
        void testPathStartsWithDollar() {
            String json = "{\"x\":\"y\"}";

            Object result = JsonUtil.getByPath(json, "$x");

            assertEquals("y", result);
        }

        @Test
        @DisplayName("路径不存在返回 null")
        void testPathNotExist() {
            String json = "{\"a\":1}";

            Object result = JsonUtil.getByPath(json, "$.b.c.d");

            assertNull(result);
        }

        @Test
        @DisplayName("布尔值返回")
        void testBooleanValue() {
            String json = "{\"flag\":true}";

            Object result = JsonUtil.getByPath(json, "$.flag");

            assertEquals(true, result);
        }

        @Test
        @DisplayName("嵌套对象返回 JsonNode")
        void testNestedObject() {
            String json = "{\"nested\":{\"key\":\"value\"}}";

            Object result = JsonUtil.getByPath(json, "$.nested");

            assertTrue(result instanceof JsonNode);
            assertEquals("value", ((JsonNode) result).get("key").asText());
        }

        @Test
        @DisplayName("null 输入返回 null")
        void testNullInput() {
            assertNull(JsonUtil.getByPath((String) null, "$.path"));
            assertNull(JsonUtil.getByPath((JsonNode) null, "$.path"));
            assertNull(JsonUtil.getByPath("{\"a\":1}", null));
            assertNull(JsonUtil.getByPath("{\"a\":1}", ""));
        }

    }

}