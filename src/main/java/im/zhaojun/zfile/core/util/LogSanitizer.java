package im.zhaojun.zfile.core.util;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.util.json.JsonUtil;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 日志脱敏工具。
 *
 * @author zhaojun
 */
public final class LogSanitizer {

    private static final String MASK = "***";

    private static final int DEFAULT_PREVIEW_LENGTH = 200;

    private static final Set<String> SENSITIVE_JSON_KEYS = Set.of(
            "password",
            "passwd",
            "pwd",
            "upload_url",
            "uploadurl",
            "download_url",
            "downloadurl",
            "actual_download_url",
            "actualdownloadurl",
            "secret",
            "secret_key",
            "secretkey",
            "private_key",
            "privatekey",
            "passphrase",
            "access_key",
            "accesskey",
            "access_key_id",
            "accesskeyid",
            "secret_access_key",
            "secretaccesskey",
            "client_secret",
            "clientsecret",
            "access_token",
            "accesstoken",
            "refresh_token",
            "refreshtoken",
            "id_token",
            "idtoken",
            "session_token",
            "sessiontoken",
            "token",
            "authorization",
            "cookie",
            "set-cookie",
            "auth_code",
            "authorization_code",
            "oauth_code"
    );

    private static final Set<String> SENSITIVE_TEXT_KEYS = buildSensitiveTextKeys();

    private static final Set<String> AUDIT_SAFE_TOKEN_KEY_SUFFIXES = Set.of(
            "tokenexpire",
            "tokenexpires",
            "tokenexpiretime",
            "tokenexpiresat",
            "tokenexpiresin",
            "tokenexpireseconds",
            "tokenexpireminutes",
            "tokenexpirehours",
            "tokenexpiredays",
            "tokenexpiry",
            "tokentime",
            "tokentimeout",
            "tokenttl",
            "tokenduration",
            "tokenvalidity",
            "tokenvalidityseconds",
            "tokenvalidityminutes",
            "tokenvalidityhours",
            "tokenvaliditydays",
            "tokenlifetime",
            "tokenlifetimeseconds",
            "tokenlifetimeminutes",
            "tokenlifetimehours",
            "tokenlifetimedays",
            "tokentype",
            "tokenendpoint",
            "tokenurl",
            "tokenuri"
    );

    private static final Pattern KEY_VALUE_PATTERN = Pattern.compile(
            "(?i)(\\b(?:access[-_]?token|refresh[-_]?token|id[-_]?token|session[-_]?token|secret[-_]?access[-_]?key|access[-_]?key[-_]?id|access[-_]?key|client[-_]?secret|secret[-_]?key|private[-_]?key|passphrase|authorization[-_]?code|auth[-_]?code|oauth[-_]?code|password|passwd|pwd|token|secret|authorization|cookie|code)\\b[\"']?\\s*[:=]\\s*)(\"[^\"]*\"|'[^']*'|(?:(?:bearer|basic|digest)\\s+)?[^,\\s&}]+)"
    );

    /**
     * 不带键名的 Bearer 令牌。令牌须含数字或 {@code . _ ~ + / = -} 之一，纯字母的 "Bearer token expired" 这类说明文字不脱敏。
     */
    private static final Pattern BEARER_TOKEN_PATTERN = Pattern.compile(
            "\\b(bearer\\s+)(?=[A-Za-z0-9._~+/=-]*[0-9._~+/=-])[A-Za-z0-9._~+/=-]+", Pattern.CASE_INSENSITIVE);

    private static final Pattern URL_PATTERN = Pattern.compile("https?://[^\\s\"'<>]+", Pattern.CASE_INSENSITIVE);

    private static final Pattern URL_QUERY_PATTERN = Pattern.compile(
            "(https?://[^?\\s\"'<>]+)\\?[^\\s\"'<>]+", Pattern.CASE_INSENSITIVE);

    private LogSanitizer() {
    }

    /**
     * 对日志文本做敏感信息脱敏。
     *
     * @param   value
     *          原始日志文本
     * @return  脱敏后的日志文本
     */
    public static String sanitize(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }

        String trimmed = value.trim();
        if (looksLikeJson(trimmed)) {
            try {
                JsonNode node = JsonUtil.parseNode(trimmed);
                if (!containsSensitiveJsonKey(node)) {
                    return value;
                }
                JsonNode sanitizedNode = sanitizeJson(node.deepCopy());
                return JsonUtil.toJson(sanitizedNode);
            } catch (RuntimeException ignored) {
                // 非法 JSON 继续按普通文本脱敏。
            }
        }

        return sanitizeText(value);
    }

    /**
     * 根据字段名判断是否直接掩码字段值。
     *
     * @param   key
     *          字段名
     * @param   value
     *          字段值
     * @return  脱敏后的字段值
     */
    public static String sanitizeValue(String key, String value) {
        if (isSensitiveKeyName(key)) {
            return MASK;
        }
        return sanitize(value);
    }

    /**
     * 根据字段名和字段值生成适合审计详情展示的脱敏值。
     * 审计详情需要展示变更前后值，字段名判断比普通运行日志更精细，避免将 token 过期时间等元数据误判为密钥。
     *
     * @param   key
     *          字段名
     * @param   value
     *          字段值
     * @return  脱敏后的审计字段值
     */
    public static String sanitizeAuditValue(String key, String value) {
        if (value == null) {
            return null;
        }
        if (isSensitiveAuditValueKey(key)) {
            return MASK;
        }
        return sanitize(value);
    }

    /**
     * 生成适合审计 detail 的异常消息，避免异常文本携带完整 URL 或敏感 query。
     *
     * @param   message
     *          原始异常消息
     * @return  脱敏后的审计消息
     */
    public static String sanitizeAuditMessage(String message) {
        if (message == null || message.isEmpty()) {
            return message;
        }
        return URL_PATTERN.matcher(sanitize(message)).replaceAll("[URL]");
    }

    /**
     * 生成保留 URL 协议、主机和路径、只掩码 query 的脱敏消息，用于诊断结果等需要看出访问了哪个地址的场景。
     *
     * @param   message
     *          原始消息
     * @return  脱敏后的消息
     */
    public static String sanitizeUrlQuery(String message) {
        if (message == null || message.isEmpty()) {
            return message;
        }
        return URL_QUERY_PATTERN.matcher(sanitize(message)).replaceAll("$1?" + MASK);
    }

    /**
     * 生成适合日志输出的响应摘要。
     *
     * @param   value
     *          原始响应内容
     * @return  响应摘要
     */
    public static String summarize(String value) {
        if (StringUtils.isBlank(value)) {
            return "空响应";
        }

        String trimmed = value.trim();
        if (looksLikeJson(trimmed)) {
            try {
                JsonNode node = JsonUtil.parseNode(trimmed);
                return summarizeJson(node);
            } catch (RuntimeException ignored) {
                // 非法 JSON 继续按普通文本摘要。
            }
        }

        return "非 JSON 响应, length=" + value.length()
                + ", preview=" + truncate(sanitize(value), DEFAULT_PREVIEW_LENGTH);
    }

    /**
     * 掩码 token、授权码、凭证 ID 等标识，保留首尾各 4 个字符用于定位。
     * 空白或不超过 8 个字符时保留首尾会暴露大部分内容，整体替换为 {@code ***}。
     *
     * @param   token
     *          原始标识
     * @return  掩码后的标识，如 {@code abcd***wxyz}
     */
    public static String maskToken(String token) {
        if (StringUtils.isBlank(token) || token.length() <= 8) {
            return MASK;
        }
        return token.substring(0, 4) + MASK + token.substring(token.length() - 4);
    }

    private static Set<String> buildSensitiveTextKeys() {
        Set<String> keys = new HashSet<>(SENSITIVE_JSON_KEYS);
        keys.add("code");
        return Set.copyOf(keys);
    }

    private static boolean looksLikeJson(String value) {
        return (value.startsWith("{") && value.endsWith("}"))
                || (value.startsWith("[") && value.endsWith("]"));
    }

    private static JsonNode sanitizeJson(JsonNode node) {
        if (node == null) {
            return null;
        }
        if (node.isObject()) {
            ObjectNode objectNode = (ObjectNode) node;
            Iterator<Map.Entry<String, JsonNode>> fields = objectNode.properties().iterator();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                String fieldName = entry.getKey();
                if (isSensitiveJsonKey(fieldName)) {
                    objectNode.put(fieldName, MASK);
                } else {
                    sanitizeJson(entry.getValue());
                }
            }
            return objectNode;
        }
        if (node.isArray()) {
            ArrayNode arrayNode = (ArrayNode) node;
            arrayNode.forEach(LogSanitizer::sanitizeJson);
        }
        return node;
    }

    private static boolean containsSensitiveJsonKey(JsonNode node) {
        if (node == null) {
            return false;
        }
        if (node.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> fields = node.properties().iterator();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                if (isSensitiveJsonKey(entry.getKey()) || containsSensitiveJsonKey(entry.getValue())) {
                    return true;
                }
            }
            return false;
        }
        if (node.isArray()) {
            for (JsonNode item : node) {
                if (containsSensitiveJsonKey(item)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String sanitizeText(String value) {
        Matcher matcher = KEY_VALUE_PATTERN.matcher(value);
        StringBuilder result = new StringBuilder(value.length());
        while (matcher.find()) {
            String replacement = matcher.group(1) + maskValue(matcher.group(2));
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(result);
        return BEARER_TOKEN_PATTERN.matcher(result).replaceAll("$1" + MASK);
    }

    private static String maskValue(String rawValue) {
        if (rawValue != null && rawValue.length() >= 2) {
            char first = rawValue.charAt(0);
            char last = rawValue.charAt(rawValue.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                return first + MASK + String.valueOf(last);
            }
        }
        return MASK;
    }

    private static boolean isSensitiveJsonKey(String key) {
        if (key == null) {
            return false;
        }
        String normalized = key.trim().toLowerCase(Locale.ROOT).replace("-", "_");
        return SENSITIVE_JSON_KEYS.contains(normalized) || isSensitiveKeyName(key);
    }

    private static boolean isSensitiveTextKey(String key) {
        if (key == null) {
            return false;
        }
        String normalized = key.trim().toLowerCase(Locale.ROOT).replace("-", "_");
        return SENSITIVE_TEXT_KEYS.contains(normalized);
    }

    private static boolean isSensitiveKeyName(String key) {
        if (key == null) {
            return false;
        }
        String normalized = normalizeKeyName(key);
        return normalized.contains("password")
                || normalized.contains("passwd")
                || normalized.contains("secret")
                || normalized.contains("privatekey")
                || normalized.contains("passphrase")
                || normalized.contains("uploadurl")
                || normalized.contains("downloadurl")
                || normalized.contains("actualdownloadurl")
                || normalized.contains("token")
                || normalized.contains("authorization")
                || normalized.contains("cookie")
                || normalized.contains("accesskey")
                || normalized.contains("authcode")
                || normalized.contains("oauthcode");
    }

    private static boolean isSensitiveAuditValueKey(String key) {
        if (key == null) {
            return false;
        }
        String normalized = normalizeKeyName(key);
        if (isAuditSafeTokenMetadataKey(normalized)) {
            return false;
        }
        return normalized.contains("password")
                || normalized.contains("passwd")
                || normalized.contains("secret")
                || normalized.contains("privatekey")
                || normalized.contains("passphrase")
                || normalized.contains("uploadurl")
                || normalized.contains("downloadurl")
                || normalized.contains("actualdownloadurl")
                || normalized.contains("authorization")
                || normalized.contains("cookie")
                || normalized.contains("accesskey")
                || normalized.contains("authcode")
                || normalized.contains("oauthcode")
                || "token".equals(normalized)
                || normalized.endsWith("token");
    }

    private static boolean isAuditSafeTokenMetadataKey(String normalizedKey) {
        if (normalizedKey == null || normalizedKey.isEmpty()) {
            return false;
        }
        return AUDIT_SAFE_TOKEN_KEY_SUFFIXES.stream().anyMatch(normalizedKey::endsWith);
    }

    private static String normalizeKeyName(String key) {
        return key.trim()
                .toLowerCase(Locale.ROOT)
                .replace("-", "")
                .replace("_", "");
    }

    private static String summarizeJson(JsonNode node) {
        if (node == null || node.isNull()) {
            return "JSON null";
        }
        if (node.isObject()) {
            StringBuilder builder = new StringBuilder("JSON object: ");
            Iterator<Map.Entry<String, JsonNode>> fields = node.properties().iterator();
            int count = 0;
            while (fields.hasNext() && count < 20) {
                Map.Entry<String, JsonNode> entry = fields.next();
                if (count > 0) {
                    builder.append(", ");
                }
                builder.append(entry.getKey()).append("=").append(describeJsonValue(entry.getKey(), entry.getValue()));
                count++;
            }
            if (fields.hasNext()) {
                builder.append(", ...");
            }
            return builder.toString();
        }
        if (node.isArray()) {
            return "JSON array: size=" + node.size();
        }
        return "JSON " + describeJsonValue("", node);
    }

    private static String describeJsonValue(String key, JsonNode node) {
        if (isSensitiveJsonKey(key)) {
            return MASK;
        }
        if (node == null || node.isNull()) {
            return "null";
        }
        if (node.isTextual()) {
            String value = node.asText();
            return isSensitiveTextKey(key) ? MASK : "string(length=" + value.length() + ")";
        }
        if (node.isNumber()) {
            return "number";
        }
        if (node.isBoolean()) {
            return "boolean";
        }
        if (node.isArray()) {
            return "array(size=" + node.size() + ")";
        }
        if (node.isObject()) {
            return "object(fields=" + node.size() + ")";
        }
        return node.getNodeType().name().toLowerCase(Locale.ROOT);
    }

    private static String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength) + "...";
    }

}