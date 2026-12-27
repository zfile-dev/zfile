package im.zhaojun.zfile.module.mcp;

import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.mcp.McpProtocolHandler.InvalidArguments;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 声明式 MCP 工具入参契约，同时驱动 {@code tools/list} 的 JSON Schema 生成与调用期递归校验。
 */
public final class McpInput {

    private final Map<String, FieldSpec> fields = new LinkedHashMap<>();

    private final Set<String> requiredFields = new LinkedHashSet<>();

    private final Set<String> nullableFields = new LinkedHashSet<>();

    private final Map<String, Integer> arrayLimits = new LinkedHashMap<>();

    private String title;

    private boolean requireNonEmpty;

    private Consumer<ObjectNode> branchValidator;

    private McpInput() {
    }

    public static McpInput input() {
        return new McpInput();
    }

    public static McpInput titled(String title) {
        return new McpInput().title(title);
    }

    public McpInput title(String title) {
        this.title = title;
        return this;
    }

    /** 通用结构校验后，按实际分支校验输入。 */
    public McpInput validateBranch(Consumer<ObjectNode> validator) {
        branchValidator = validator;
        return this;
    }

    public McpInput itemLimit(String field, int max) {
        arrayLimits.put(field, max);
        return this;
    }

    public McpInput requireNonEmpty() {
        this.requireNonEmpty = true;
        return this;
    }

    public McpInput required(String... names) {
        for (String name : names) {
            requiredFields.add(Objects.requireNonNull(name));
        }
        return this;
    }

    public McpInput allowNull(String... names) {
        for (String name : names) {
            nullableFields.add(Objects.requireNonNull(name));
        }
        return this;
    }

    public McpInput string(String name, String description) {
        return addField(name, FieldSpec.string(description, false));
    }

    public McpInput nonBlankString(String name, String description) {
        return addField(name, FieldSpec.string(description, true));
    }

    public McpInput integer(String name, String description) {
        return addField(name, FieldSpec.integer(description, Integer.MIN_VALUE, Integer.MAX_VALUE));
    }

    public McpInput integer(String name, String description, int min, int max) {
        return addField(name, FieldSpec.integer(description, min, max));
    }

    public McpInput longInt(String name, String description) {
        return addField(name, FieldSpec.longInt(description, Long.MIN_VALUE, Long.MAX_VALUE));
    }

    public McpInput longInt(String name, String description, long min, long max) {
        return addField(name, FieldSpec.longInt(description, min, max));
    }

    public McpInput number(String name, String description) {
        return addField(name, FieldSpec.number(description, null, null));
    }

    public McpInput number(String name, String description, double min, double max) {
        return addField(name, FieldSpec.number(description, min, max));
    }

    public McpInput bool(String name, String description) {
        return addField(name, FieldSpec.bool(description));
    }

    public McpInput choice(String name, String description, String... choices) {
        return choice(name, description, List.of(choices));
    }

    public McpInput choice(String name, String description, Collection<String> choices) {
        return addField(name, FieldSpec.choice(description, List.copyOf(choices), false));
    }

    /**
     * 声明按当前授权动态过滤枚举值的字段。
     * 校验阶段仅检查字符串类型，由工具处理器结合完整贡献表区分“未知值”与“已撤权值”。
     */
    public McpInput licensedChoice(String name, String description, Collection<String> visibleChoices) {
        return addField(name, FieldSpec.choice(description, List.copyOf(visibleChoices), true));
    }

    public McpInput object(String name, String description, McpInput nestedSchema) {
        return addField(name, FieldSpec.object(description, Objects.requireNonNull(nestedSchema)));
    }

    public McpInput openObject(String name, String description) {
        return addField(name, FieldSpec.openObject(description));
    }

    public McpInput anyOfObject(String name, String description, List<McpInput> branches) {
        return addField(name, FieldSpec.anyOfObject(description, List.copyOf(branches)));
    }

    public McpInput mapOfStrings(String name, String description) {
        return addField(name, FieldSpec.mapOfStrings(description));
    }

    public McpInput stringArray(String name, String description) {
        return addField(name, FieldSpec.stringArray(description, null));
    }

    public McpInput choiceArray(String name, String description, Collection<String> choices) {
        return addField(name, FieldSpec.stringArray(description, List.copyOf(choices)));
    }

    public McpInput integerArray(String name, String description) {
        return addField(name, FieldSpec.integerArray(description));
    }

    public McpInput objectArray(String name, String description, McpInput itemSchema) {
        return addField(name, FieldSpec.objectArray(description, Objects.requireNonNull(itemSchema)));
    }

    public McpInput anyOfObjectArray(String name, String description, List<McpInput> itemBranches) {
        return addField(name, FieldSpec.anyOfObjectArray(description, List.copyOf(itemBranches)));
    }

    private McpInput addField(String name, FieldSpec spec) {
        fields.put(Objects.requireNonNull(name), spec);
        return this;
    }

    public Set<String> fieldNames() {
        return Collections.unmodifiableSet(fields.keySet());
    }

    public ObjectNode schema() {
        ObjectNode root = JsonUtil.createObject();
        if (title != null && !title.isBlank()) {
            root.put("title", title);
        }
        root.put("type", "object");
        if (fields.isEmpty()) {
            return root.put("additionalProperties", false);
        }
        ObjectNode properties = root.putObject("properties");
        for (var entry : fields.entrySet()) {
            ObjectNode propertySchema = entry.getValue().toSchema();
            if (nullableFields.contains(entry.getKey())) {
                propertySchema = nullableSchema(propertySchema);
            }
            if (arrayLimits.containsKey(entry.getKey())) {
                propertySchema.put("minItems", 1).put("maxItems", arrayLimits.get(entry.getKey()));
            }
            properties.set(entry.getKey(), propertySchema);
        }
        if (!requiredFields.isEmpty()) {
            ArrayNode required = root.putArray("required");
            for (String name : requiredFields) {
                required.add(name);
            }
        }
        if (requireNonEmpty) {
            root.put("minProperties", 1);
        }
        root.put("additionalProperties", false);
        return root;
    }

    private static ObjectNode nullableSchema(ObjectNode schema) {
        String type = schema.get("type").stringValue();
        schema.putArray("type").add(type).add("null");
        if (schema.get("enum") instanceof ArrayNode values) {
            values.addNull();
        }
        return schema;
    }

    public void validate(ObjectNode arguments) {
        validate(arguments, "");
    }

    public void validate(ObjectNode arguments, String rootPath) {
        if (arguments == null) {
            throw new InvalidArguments((rootPath.isEmpty() ? "参数" : rootPath) + " 必须是对象");
        }
        if (requireNonEmpty && arguments.isEmpty()) {
            throw new InvalidArguments((rootPath.isEmpty() ? "参数" : rootPath) + " 至少包含一个更新字段");
        }
        var missing = requiredFields.stream().filter(name -> !arguments.has(name))
                .map(name -> joinPath(rootPath, name)).toList();
        if (!missing.isEmpty()) {
            throw InvalidArguments.missing(missing);
        }
        for (var entry : arguments.properties()) {
            String name = entry.getKey();
            String path = joinPath(rootPath, name);
            FieldSpec spec = fields.get(name);
            if (spec == null) {
                throw InvalidArguments.invalid(path, "未知参数 " + path);
            }
            JsonNode value = entry.getValue();
            if (value.isNull()) {
                if (!nullableFields.contains(name)) {
                    throw InvalidArguments.invalid(path, "参数 " + path + " 不能为 null");
                }
                continue;
            }
            McpOutputSanitizer.rejectMaskedInput(name, value, path, false);
            Integer max = arrayLimits.get(name);
            if (max != null && (value.isEmpty() || value.size() > max)) {
                throw InvalidArguments.invalid(path, path + " 需要 1 至 " + max + " 项");
            }
            spec.validate(value, path);
        }
        if (branchValidator != null) {
            branchValidator.accept(arguments);
        }
    }

    public static int requireInt(ObjectNode args, String name) {
        if (!args.has(name) || args.get(name).isNull()) {
            throw InvalidArguments.missing(List.of(name));
        }
        JsonNode node = args.get(name);
        if (!node.isIntegralNumber() || !node.canConvertToInt()) {
            throw InvalidArguments.invalid(name, "参数 " + name + " 必须是整数");
        }
        return node.intValue();
    }

    public static int optionalInt(ObjectNode args, String name, int defaultValue) {
        if (!args.has(name) || args.get(name).isNull()) {
            return defaultValue;
        }
        return requireInt(args, name);
    }

    public static String requireString(ObjectNode args, String name) {
        if (!args.has(name) || args.get(name).isNull()) {
            throw InvalidArguments.missing(List.of(name));
        }
        JsonNode node = args.get(name);
        if (!node.isString() || node.stringValue().isBlank()) {
            throw InvalidArguments.invalid(name, "参数 " + name + " 不能为空白");
        }
        return node.stringValue();
    }

    public static String optionalString(ObjectNode args, String name, String defaultValue) {
        if (!args.has(name) || args.get(name).isNull()) {
            return defaultValue;
        }
        JsonNode node = args.get(name);
        if (!node.isString()) {
            throw InvalidArguments.invalid(name, "参数 " + name + " 必须是字符串");
        }
        return node.stringValue();
    }

    public static ObjectNode requireObject(ObjectNode args, String name) {
        if (!args.has(name) || args.get(name).isNull()) {
            throw InvalidArguments.missing(List.of(name));
        }
        if (!(args.get(name) instanceof ObjectNode object)) {
            throw InvalidArguments.invalid(name, "参数 " + name + " 必须是对象");
        }
        return object;
    }

    public static ObjectNode optionalObject(ObjectNode args, String name) {
        if (!args.has(name) || args.get(name).isNull()) {
            return null;
        }
        if (!(args.get(name) instanceof ObjectNode object)) {
            throw InvalidArguments.invalid(name, "参数 " + name + " 必须是对象");
        }
        return object;
    }

    public static void rejectUnexpectedFields(ObjectNode args, String... allowed) {
        Set<String> allowedSet = Set.of(allowed);
        for (String name : args.propertyNames()) {
            if (!allowedSet.contains(name)) {
                throw InvalidArguments.invalid(name, "当前模式下不允许传入参数 " + name);
            }
        }
    }

    private static String joinPath(String parent, String field) {
        return parent.isEmpty() ? field : parent + "." + field;
    }

    private enum Kind {

        STRING,

        INTEGER,

        LONG,

        NUMBER,

        BOOLEAN,

        CHOICE,

        OBJECT,

        OPEN_OBJECT,

        ANY_OF_OBJECT,

        MAP_OF_STRINGS,

        STRING_ARRAY,

        INTEGER_ARRAY,

        OBJECT_ARRAY,

        ANY_OF_OBJECT_ARRAY

    }

    private record FieldSpec(Kind kind, String description, boolean nonBlank, boolean licensed,
                             Long minInt, Long maxInt, Double minNumber, Double maxNumber,
                             List<String> choices, McpInput nested, List<McpInput> branches) {

        static FieldSpec string(String description, boolean nonBlank) {
            return new FieldSpec(Kind.STRING, description, nonBlank, false, null, null, null, null, null, null, null);
        }

        static FieldSpec integer(String description, int min, int max) {
            Long boundedMin = min == Integer.MIN_VALUE ? null : (long) min;
            Long boundedMax = max == Integer.MAX_VALUE ? null : (long) max;
            return new FieldSpec(Kind.INTEGER, description, false, false, boundedMin, boundedMax, null, null, null, null, null);
        }

        static FieldSpec longInt(String description, long min, long max) {
            Long boundedMin = min == Long.MIN_VALUE ? null : min;
            Long boundedMax = max == Long.MAX_VALUE ? null : max;
            return new FieldSpec(Kind.LONG, description, false, false, boundedMin, boundedMax, null, null, null, null, null);
        }

        static FieldSpec number(String description, Double min, Double max) {
            return new FieldSpec(Kind.NUMBER, description, false, false, null, null, min, max, null, null, null);
        }

        static FieldSpec bool(String description) {
            return new FieldSpec(Kind.BOOLEAN, description, false, false, null, null, null, null, null, null, null);
        }

        static FieldSpec choice(String description, List<String> choices, boolean licensed) {
            return new FieldSpec(Kind.CHOICE, description, false, licensed, null, null, null, null, choices, null, null);
        }

        static FieldSpec object(String description, McpInput nested) {
            return new FieldSpec(Kind.OBJECT, description, false, false, null, null, null, null, null, nested, null);
        }

        static FieldSpec openObject(String description) {
            return new FieldSpec(Kind.OPEN_OBJECT, description, false, false, null, null, null, null, null, null, null);
        }

        static FieldSpec anyOfObject(String description, List<McpInput> branches) {
            return new FieldSpec(Kind.ANY_OF_OBJECT, description, false, false, null, null, null, null, null, null, branches);
        }

        static FieldSpec mapOfStrings(String description) {
            return new FieldSpec(Kind.MAP_OF_STRINGS, description, false, false, null, null, null, null, null, null, null);
        }

        static FieldSpec stringArray(String description, List<String> choices) {
            return new FieldSpec(Kind.STRING_ARRAY, description, false, false, null, null, null, null, choices, null, null);
        }

        static FieldSpec integerArray(String description) {
            return new FieldSpec(Kind.INTEGER_ARRAY, description, false, false, null, null, null, null, null, null, null);
        }

        static FieldSpec objectArray(String description, McpInput itemSchema) {
            return new FieldSpec(Kind.OBJECT_ARRAY, description, false, false, null, null, null, null, null, itemSchema, null);
        }

        static FieldSpec anyOfObjectArray(String description, List<McpInput> branches) {
            return new FieldSpec(Kind.ANY_OF_OBJECT_ARRAY, description, false, false, null, null, null, null, null, null, branches);
        }

        ObjectNode toSchema() {
            ObjectNode node = switch (kind) {
                case STRING -> {
                    ObjectNode schema = JsonUtil.createObject().put("type", "string");
                    if (nonBlank) {
                        schema.put("minLength", 1);
                    }
                    yield schema;
                }
                case INTEGER, LONG -> {
                    ObjectNode schema = JsonUtil.createObject().put("type", "integer");
                    if (minInt != null) {
                        schema.put("minimum", minInt);
                    }
                    if (maxInt != null) {
                        schema.put("maximum", maxInt);
                    }
                    yield schema;
                }
                case NUMBER -> {
                    ObjectNode schema = JsonUtil.createObject().put("type", "number");
                    if (minNumber != null) {
                        schema.put("minimum", minNumber);
                    }
                    if (maxNumber != null) {
                        schema.put("maximum", maxNumber);
                    }
                    yield schema;
                }
                case BOOLEAN -> JsonUtil.createObject().put("type", "boolean");
                case CHOICE -> {
                    ObjectNode schema = JsonUtil.createObject().put("type", "string");
                    schema.set("enum", JsonUtil.toJsonNode(choices));
                    yield schema;
                }
                case OBJECT -> nested.schema();
                case OPEN_OBJECT -> JsonUtil.createObject().put("type", "object");
                case ANY_OF_OBJECT -> {
                    ObjectNode schema = JsonUtil.createObject().put("type", "object");
                    ArrayNode anyOf = schema.putArray("anyOf");
                    for (McpInput branch : branches) {
                        anyOf.add(branch.schema());
                    }
                    yield schema;
                }
                case MAP_OF_STRINGS -> {
                    ObjectNode schema = JsonUtil.createObject().put("type", "object");
                    schema.putObject("additionalProperties").put("type", "string");
                    yield schema;
                }
                case STRING_ARRAY -> {
                    ObjectNode schema = JsonUtil.createObject().put("type", "array");
                    var items = schema.putObject("items").put("type", "string");
                    if (choices != null) {
                        schema.put("minItems", 1);
                        items.set("enum", JsonUtil.toJsonNode(choices));
                    }
                    yield schema;
                }
                case INTEGER_ARRAY -> {
                    ObjectNode schema = JsonUtil.createObject().put("type", "array");
                    schema.putObject("items").put("type", "integer");
                    yield schema;
                }
                case OBJECT_ARRAY -> {
                    ObjectNode schema = JsonUtil.createObject().put("type", "array");
                    schema.set("items", nested.schema());
                    yield schema;
                }
                case ANY_OF_OBJECT_ARRAY -> {
                    ObjectNode schema = JsonUtil.createObject().put("type", "array");
                    ArrayNode anyOf = schema.putObject("items").putArray("anyOf");
                    for (McpInput branch : branches) {
                        anyOf.add(branch.schema());
                    }
                    yield schema;
                }
            };
            if (description != null && !description.isBlank()) {
                node.put("description", description);
            }
            return node;
        }

        void validate(JsonNode value, String path) {
            switch (kind) {
                case STRING -> {
                    if (!value.isString()) {
                        throw InvalidArguments.invalid(path, "参数 " + path + " 类型无效，期望 string");
                    }
                    if (nonBlank && value.stringValue().isBlank()) {
                        throw InvalidArguments.invalid(path, "参数 " + path + " 不能为空白");
                    }
                }
                case INTEGER -> {
                    if (!value.isIntegralNumber() || !value.canConvertToInt()) {
                        throw InvalidArguments.invalid(path, "参数 " + path + " 类型无效，期望 integer");
                    }
                    validateIntRange(value.longValue(), path);
                }
                case LONG -> {
                    if (!value.isIntegralNumber() || !value.canConvertToLong()) {
                        throw InvalidArguments.invalid(path, "参数 " + path + " 类型无效，期望 integer");
                    }
                    validateIntRange(value.longValue(), path);
                }
                case NUMBER -> {
                    if (!value.isNumber()) {
                        throw InvalidArguments.invalid(path, "参数 " + path + " 类型无效，期望 number");
                    }
                    double num = value.doubleValue();
                    if ((minNumber != null && num < minNumber) || (maxNumber != null && num > maxNumber)) {
                        throw InvalidArguments.invalid(path, "参数 " + path + " 超出允许范围");
                    }
                }
                case BOOLEAN -> {
                    if (!value.isBoolean()) {
                        throw InvalidArguments.invalid(path, "参数 " + path + " 类型无效，期望 boolean");
                    }
                }
                case CHOICE -> {
                    if (!value.isString()) {
                        throw InvalidArguments.invalid(path, "参数 " + path + " 类型无效，期望 string");
                    }
                    if (!licensed && !choices.contains(value.stringValue())) {
                        throw InvalidArguments.invalid(path, "参数 " + path + " 取值无效，允许值：" + String.join(", ", choices));
                    }
                }
                case OBJECT -> {
                    if (!(value instanceof ObjectNode object)) {
                        throw InvalidArguments.invalid(path, "参数 " + path + " 类型无效，期望 object");
                    }
                    nested.validate(object, path);
                }
                case OPEN_OBJECT, ANY_OF_OBJECT -> {
                    if (!value.isObject()) {
                        throw InvalidArguments.invalid(path, "参数 " + path + " 类型无效，期望 object");
                    }
                }
                case MAP_OF_STRINGS -> {
                    if (!(value instanceof ObjectNode object)) {
                        throw InvalidArguments.invalid(path, "参数 " + path + " 类型无效，期望 object");
                    }
                    for (var entry : object.properties()) {
                        if (!entry.getValue().isString()) {
                            throw InvalidArguments.invalid(path, "参数 " + path + "." + entry.getKey() + " 类型无效，期望 string");
                        }
                    }
                }
                case STRING_ARRAY -> {
                    if (!value.isArray()) {
                        throw InvalidArguments.invalid(path, "参数 " + path + " 类型无效，期望 array");
                    }
                    if (choices != null && value.isEmpty()) {
                        throw InvalidArguments.invalid(path, "参数 " + path + " 不能为空数组");
                    }
                    for (int i = 0; i < value.size(); i++) {
                        if (!value.get(i).isString()) {
                            throw InvalidArguments.invalid(path + "[" + i + "]", "参数 " + path + "[" + i + "] 类型无效，期望 string");
                        }
                        if (choices != null && !choices.contains(value.get(i).stringValue())) {
                            throw InvalidArguments.invalid(path + "[" + i + "]", "参数 " + path + "[" + i + "] 必须取自 " + choices);
                        }
                    }
                }
                case INTEGER_ARRAY -> {
                    if (!value.isArray()) {
                        throw InvalidArguments.invalid(path, "参数 " + path + " 类型无效，期望 array");
                    }
                    for (int i = 0; i < value.size(); i++) {
                        JsonNode item = value.get(i);
                        if (!item.isIntegralNumber() || !item.canConvertToInt()) {
                            throw InvalidArguments.invalid(path + "[" + i + "]", "参数 " + path + "[" + i + "] 类型无效，期望 integer");
                        }
                    }
                }
                case OBJECT_ARRAY -> {
                    if (!value.isArray()) {
                        throw InvalidArguments.invalid(path, "参数 " + path + " 类型无效，期望 array");
                    }
                    for (int i = 0; i < value.size(); i++) {
                        if (!(value.get(i) instanceof ObjectNode item)) {
                            throw InvalidArguments.invalid(path + "[" + i + "]", "参数 " + path + "[" + i + "] 类型无效，期望 object");
                        }
                        nested.validate(item, path + "[" + i + "]");
                    }
                }
                case ANY_OF_OBJECT_ARRAY -> {
                    if (!value.isArray()) {
                        throw InvalidArguments.invalid(path, "参数 " + path + " 类型无效，期望 array");
                    }
                    for (int i = 0; i < value.size(); i++) {
                        if (!value.get(i).isObject()) {
                            throw InvalidArguments.invalid(path + "[" + i + "]", "参数 " + path + "[" + i + "] 类型无效，期望 object");
                        }
                    }
                }
            }
        }

        private void validateIntRange(long value, String path) {
            if (minInt != null && value < minInt) {
                throw InvalidArguments.invalid(path, "参数 " + path + " 不能小于 " + minInt);
            }
            if (maxInt != null && value > maxInt) {
                throw InvalidArguments.invalid(path, "参数 " + path + " 不能大于 " + maxInt);
            }
        }

    }

}