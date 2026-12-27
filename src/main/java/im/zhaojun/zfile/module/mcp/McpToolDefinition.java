package im.zhaojun.zfile.module.mcp;

import im.zhaojun.zfile.core.util.json.JsonUtil;
import tools.jackson.databind.node.ObjectNode;

import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

public record McpToolDefinition(String name, String description, Supplier<ObjectNode> inputSchema,
                                McpScope scope, McpLicenseTier requiredTier, McpToolAnnotations annotations,
                                Consumer<ObjectNode> validator, Function<ObjectNode, McpToolResult> handler) {

    public ObjectNode outputSchema() {
        var schema = JsonUtil.createObject().put("type", "object");
        String fields = switch (McpToolPolicy.id(this)) {
            case "file_list", "storage_list", "user_list", "visitor_share_files", "storage_permissions_get", "sso_list" ->
                    "items total hasMore nextOffset";
            case "file_search", "file_search_status" -> "items matchedTotal completed truncated hasMore nextOffset";
            case "storage_rules_preview", "access_rule_preview" -> "items truncated";
            case "file_upload_check", "storage_rules_get", "storage_rules_replace", "storage_types", "permission_template_list" -> "items";
            case "file_upload_start", "file_upload_status", "file_upload_chunk" -> "uploadId size nextOffset maxChunkBytes expiresAt";
            case "file_upload", "file_write_text", "file_upload_complete" -> "name renamed skipped";
            case "favorite_add", "storage_copy", "user_copy", "user_save", "permission_template_save", "sso_save" -> "id";
            case "config_patch", "file_mkdir", "file_rename", "file_upload_abort", "favorite_remove", "permission_template_delete",
                    "storage_permissions_save", "user_permissions_batch", "user_login_policy_batch", "user_toggle", "user_delete",
                    "storage_toggle", "storage_delete", "share_delete", "shortlink_delete", "my_share_delete", "my_shortlink_delete",
                    "sso_delete" -> "ok";
            case "favorite_list", "share_list", "shortlink_list", "my_share_list", "my_shortlink_list" -> "items total hasMore nextPage";
            case "logs_query" -> "items total hasMore nextPage nextBeforeId content nextOffset truncated";
            case "logs_stats" -> "items truncated";
            case "file_info_batch", "file_copy", "file_move", "file_delete" -> "items successCount failCount partialFailure";
            case "file_info" -> "name fullPath type";
            case "file_read_text" -> "text bytesRead nextOffset eof";
            case "file_download", "visitor_share_read" -> "dataBase64 bytesRead nextOffset eof";
            case "file_document" -> "text truncated";
            case "file_media_info" -> "format durationSeconds width height sampleRate channels bitsPerSample partial";
            case "file_thumbnail" -> "mimeType bytesRead";
            case "user_access_diagnose" -> "allowed matchedRules";
            default -> "";
        };
        if (!fields.isEmpty()) {
            var properties = schema.putObject("properties");
            for (String field : fields.split(" ")) {
                properties.putObject(field).put("type", switch (field) {
                    case "items", "matchedRules" -> "array";
                    case "ok", "completed", "skipped", "renamed", "hasMore", "truncated", "partialFailure", "eof", "allowed", "partial" -> "boolean";
                    case "name", "fullPath", "type", "uploadId", "dataBase64", "text", "content", "format", "mimeType" -> "string";
                    case "durationSeconds" -> "number";
                    default -> "integer";
                });
            }
        }
        return schema;
    }

    public McpToolDefinition {
        if (name == null || name.isBlank() || description == null || description.isBlank()) {
            throw new IllegalArgumentException("工具名称与描述不能为空");
        }
        Objects.requireNonNull(inputSchema);
        Objects.requireNonNull(scope);
        Objects.requireNonNull(requiredTier);
        Objects.requireNonNull(annotations);
        Objects.requireNonNull(validator);
        Objects.requireNonNull(handler);
    }
}