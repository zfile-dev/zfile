package im.zhaojun.zfile.module.mcp.tool;

import im.zhaojun.zfile.module.mcp.McpProtocolHandler.InvalidArguments;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.exc.InvalidFormatException;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;
import tools.jackson.databind.json.JsonMapper;

import java.util.Collection;
import java.util.List;
import java.util.Set;

@Component
@RequiredArgsConstructor
class McpRequestBinding {

    private static final JsonMapper MAPPER = JsonMapper.builderWithJackson2Defaults()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .build();

    private final Validator validator;

    <T> T read(JsonNode node, Class<T> type) {
        return read(node, type, "");
    }

    <T> T read(JsonNode node, Class<T> type, String rootPath) {
        try {
            return MAPPER.treeToValue(node, type);
        } catch (JacksonException e) {
            throw new InvalidArguments(formatBindingError(e, rootPath), e,
                    List.of(prefixPath(rootPath, extractPath(e.getPath()))), false);
        }
    }

    <T> T update(T target, JsonNode fields, String rootPath) {
        try {
            return MAPPER.readerForUpdating(target).readValue(fields);
        } catch (JacksonException e) {
            throw new InvalidArguments(formatBindingError(e, rootPath), e,
                    List.of(prefixPath(rootPath, extractPath(e.getPath()))), false);
        }
    }

    <T> T validated(JsonNode node, Class<T> type) {
        return validated(node, type, "");
    }

    <T> T validated(JsonNode node, Class<T> type, String rootPath) {
        return validate(read(node, type, rootPath), rootPath);
    }

    <T> T validate(T value) {
        return validate(value, "");
    }

    <T> T validate(T value, String rootPath) {
        Set<ConstraintViolation<T>> violations = validator.validate(value);
        if (!violations.isEmpty()) {
            ConstraintViolation<T> first = violations.iterator().next();
            String path = prefixPath(rootPath, first.getPropertyPath().toString());
            throw InvalidArguments.invalid(path, path + " " + first.getMessage());
        }
        return value;
    }

    <T> T validateProperties(T value, Collection<String> propertyNames, String rootPath) {
        for (String property : propertyNames) {
            Set<ConstraintViolation<T>> violations = validator.validateProperty(value, property);
            if (!violations.isEmpty()) {
                ConstraintViolation<T> first = violations.iterator().next();
                String path = prefixPath(rootPath, property);
                throw InvalidArguments.invalid(path, path + " " + first.getMessage());
            }
        }
        return value;
    }

    private static String formatBindingError(JacksonException exception, String rootPath) {
        String fieldPath = prefixPath(rootPath, extractPath(exception.getPath()));
        if (exception instanceof UnrecognizedPropertyException unrecognized) {
            String property = fieldPath.isEmpty() ? unrecognized.getPropertyName() : fieldPath;
            return "未知参数 " + property;
        }
        if (exception instanceof InvalidFormatException invalidFormat) {
            return describeExpectedType(fieldPath, invalidFormat.getTargetType());
        }
        if (exception instanceof MismatchedInputException mismatched) {
            return describeExpectedType(fieldPath, mismatched.getTargetType());
        }
        return fieldPath.isEmpty() ? "参数格式无效" : "参数 " + fieldPath + " 格式无效";
    }

    private static String describeExpectedType(String fieldPath, Class<?> targetType) {
        String target = fieldPath.isEmpty() ? "参数" : "参数 " + fieldPath;
        if (targetType == null) {
            return target + " 格式无效";
        }
        if (targetType.isEnum()) {
            return target + " 枚举值无效";
        }
        if (targetType == Boolean.class || targetType == boolean.class) {
            return target + " 类型无效，期望 boolean";
        }
        if (targetType == Integer.class || targetType == int.class || targetType == Long.class || targetType == long.class) {
            return target + " 类型无效，期望 integer";
        }
        if (Number.class.isAssignableFrom(targetType) || targetType == double.class || targetType == float.class) {
            return target + " 类型无效，期望 number";
        }
        if (targetType == String.class) {
            return target + " 类型无效，期望 string";
        }
        if (Collection.class.isAssignableFrom(targetType) || targetType.isArray()) {
            return target + " 类型无效，期望 array";
        }
        return target + " 格式无效";
    }

    private static String extractPath(List<JacksonException.Reference> references) {
        if (references == null || references.isEmpty()) {
            return "";
        }
        StringBuilder path = new StringBuilder();
        for (JacksonException.Reference reference : references) {
            if (reference.getPropertyName() != null) {
                if (!path.isEmpty()) {
                    path.append('.');
                }
                path.append(reference.getPropertyName());
            } else if (reference.getIndex() >= 0) {
                path.append('[').append(reference.getIndex()).append(']');
            }
        }
        return path.toString();
    }

    private static String prefixPath(String rootPath, String fieldPath) {
        if (rootPath == null || rootPath.isEmpty()) {
            return fieldPath;
        }
        if (fieldPath == null || fieldPath.isEmpty()) {
            return rootPath;
        }
        return fieldPath.startsWith("[") ? rootPath + fieldPath : rootPath + "." + fieldPath;
    }

}