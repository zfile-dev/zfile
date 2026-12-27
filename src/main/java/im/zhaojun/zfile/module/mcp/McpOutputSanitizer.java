package im.zhaojun.zfile.module.mcp;

import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceParamDef;
import im.zhaojun.zfile.module.storage.model.enums.StorageParamTypeEnum;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class McpOutputSanitizer {

    private static final String MASK = "[REDACTED]";

    private static final List<String> SENSITIVE = List.of(
            "password", "passwd", "pwd", "secret", "privatekey",
            "passphrase", "token", "authcode", "rsahexkey", "salt", "accesskey", "apikey", "authorization",
            "cookie", "keyhash", "plainkey", "credential");

    private static final Set<String> SAFE = Set.of("tokentime", "proxytokentime", "refreshtokenexpiredat",
            "passwordconfigured", "passwordminlength", "passwordexpiredays", "passwordhistorycount",
            "passwordminstrength", "passwordresetenabled", "passwordchangelogoutsessions", "defaultsavepwd",
            "showfolderpasswordbadge", "ignorepassword", "passwordpattern", "haspassword", "clearpassword",
            "enablepassword", "authorizationendpoint", "tokenendpoint", "tokenurl", "jwksuri");

    private McpOutputSanitizer() {
    }

    public static JsonNode sanitize(McpToolResult result) {
        JsonNode copy = result.value().deepCopy();
        redact(copy, "", result.exemptPaths(), Set.of());
        return copy;
    }

    /** 使用存储源参数定义处理字段名本身不含敏感关键词的密码参数。 */
    public static JsonNode sanitizeStorage(JsonNode parameters, Collection<StorageSourceParamDef> definitions) {
        Set<String> keys = new HashSet<>();
        for (var field : definitions) {
            if (isStorageCredential(field)) {
                keys.add(field.getKey());
            }
        }
        JsonNode copy = parameters.deepCopy();
        redact(copy, "", Set.of(), keys);
        return copy;
    }

    private static void redact(JsonNode node, String path, Set<String> exemptPaths, Set<String> storageSecrets) {
        if (node instanceof ObjectNode object) {
            boolean secretParameter = StorageParamTypeEnum.PASSWORD.getValue().equalsIgnoreCase(object.path("type").stringValue(null))
                    || isSecretParameter(object.path("key"), storageSecrets)
                    || isSecretParameter(object.path("name"), storageSecrets);
            for (var entry : object.properties()) {
                String key = entry.getKey();
                String childPath = path + "/" + key.replace("~", "~0").replace("/", "~1");
                JsonNode value = entry.getValue();
                boolean parameterValue = secretParameter && ("value".equals(key) || "defaultValue".equals(key));
                if ((parameterValue || storageSecrets.contains(key) || sensitive(key)) && !exemptPaths.contains(childPath)
                        && (value.isContainer() || (value.isString() && !value.stringValue().isEmpty()))) {
                    object.put(key, MASK);
                } else {
                    redact(value, childPath, exemptPaths, storageSecrets);
                }
            }
        } else if (node.isArray()) {
            for (int i = 0; i < node.size(); i++) {
                redact(node.get(i), path + "/" + i, exemptPaths, storageSecrets);
            }
        }
    }

    private static boolean isSecretParameter(JsonNode field, Set<String> storageSecrets) {
        return field.isString() && (storageSecrets.contains(field.stringValue()) || sensitive(field.stringValue()));
    }

    public static void rejectMaskedInput(String key, JsonNode value, String path, boolean passwordParameter) {
        if (value.isString() && MASK.equals(value.stringValue()) && (passwordParameter || sensitive(key))) {
            throw McpProtocolHandler.InvalidArguments.invalid(path, "参数 " + path + " 不能使用脱敏占位符，保留原值请省略该字段");
        }
    }

    public static boolean isStorageCredential(StorageSourceParamDef field) {
        return field.getType() == StorageParamTypeEnum.PASSWORD || sensitive(field.getKey()) || "appKey".equals(field.getKey());
    }

    private static boolean sensitive(String key) {
        String name = key.toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
        return !SAFE.contains(name) && SENSITIVE.stream().anyMatch(name::contains);
    }

    public static String errorMessage(String message) {
        return LogSanitizer.sanitizeUrlQuery(message == null ? "工具执行失败" : message);
    }

}