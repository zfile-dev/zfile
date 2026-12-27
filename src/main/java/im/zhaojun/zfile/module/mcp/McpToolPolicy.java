package im.zhaojun.zfile.module.mcp;

import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.HashSet;
import java.util.Set;

/** 工具名决定入口，实际参数决定是否还需独立操作授权。 */
public final class McpToolPolicy {

    private static final Set<String> READ_WRITE_FILES = Set.of(
            "file_list", "file_info", "file_info_batch", "file_document", "file_media_info", "file_thumbnail",
            "file_read_text", "file_download", "file_search", "file_search_status",
            "file_search_cancel", "file_upload_check", "file_upload", "file_upload_start", "file_upload_chunk",
            "file_upload_status", "file_upload_complete", "file_upload_abort", "file_write_text", "file_mkdir",
            "file_copy", "file_move", "file_rename", "file_delete", "file_share_create", "file_link_create",
            "favorite_list", "favorite_add", "favorite_remove", "favorite_clear_invalid",
            "visitor_share_info", "visitor_share_files", "visitor_share_read",
            "my_share_list", "my_share_delete", "my_shortlink_list", "my_shortlink_delete",
            "my_dircache_refresh", "my_dircache_clear", "my_dircache_rule_get", "my_dircache_rule_save");

    private static final Set<String> SCOPED_ADMIN = Set.of(
            "user_access_diagnose", "storage_list", "storage_get", "storage_toggle", "storage_permissions_get", "storage_permissions_save",
            "storage_rules_get", "storage_rules_preview", "storage_rules_replace", "user_permissions_batch",
            "access_rule_policy_get", "access_rule_policy_save", "access_rule_copy", "access_rule_preview",
            "dircache_storage_get", "dircache_storage_update", "dircache_rule_get", "dircache_rule_save", "dircache_tree",
            "dircache_clear", "thumbnail_storage_set_enabled", "storage_status");

    private McpToolPolicy() {
    }

    public static String id(McpToolDefinition tool) {
        return tool.name().replaceFirst("^zfile_", "");
    }

    public static boolean supportsStorageScope(McpToolDefinition tool) {
        return READ_WRITE_FILES.contains(id(tool)) || SCOPED_ADMIN.contains(id(tool));
    }

    public static boolean personal(McpToolDefinition tool) {
        return tool.scope() == McpScope.FILE_READ || tool.scope() == McpScope.FILE_WRITE;
    }

    public static Set<String> optionalOperations(McpToolDefinition tool) {
        return switch (id(tool)) {
            case "user_save" -> Set.of("switch", "grant", "credentials");
            case "storage_save", "storage_toggle", "user_toggle" -> Set.of("switch");
            case "config_patch" -> Set.of("sensitive");
            default -> Set.of();
        };
    }

    public static Set<String> requiredOperations(McpToolDefinition tool, ObjectNode args) {
        String id = id(tool);
        var fields = args.path("fields");
        Set<String> operations = new HashSet<>();
        if (id.equals("user_toggle") || id.equals("storage_toggle")
                || (id.equals("user_save") || id.equals("storage_save")) && fields.has("enable")) {
            operations.add("switch");
        }
        if (id.equals("user_save")) {
            if ("replace".equals(args.path("grantMode").stringValue(""))) {
                operations.add("grant");
            }
            if (args.has("id") && (fields.has("password") || fields.has("email") || fields.has("emailVerified"))) {
                operations.add("credentials");
            }
        }
        if (id.equals("config_patch") && sensitive(args.path("section").stringValue(""), fields)) {
            operations.add("sensitive");
        }
        return operations;
    }

    private static boolean sensitive(String section, JsonNode fields) {
        if (Set.of("access", "security", "session", "guest", "registration", "webdav").contains(section)) {
            return true;
        }
        return fields.propertyNames().stream().anyMatch(k -> k.endsWith("Js") || k.endsWith("Css")
                || k.endsWith("Secret") || k.endsWith("AccessKey") || k.equals("frontDomain")
                || k.equals("forceBackendAddress") || k.equals("onlyOfficeUrl")
                || k.equals("onlyOfficeCallbackBaseUrl") || k.equals("kkFileViewUrl"));
    }

    public static boolean demoBlocked(McpToolDefinition tool, ObjectNode args) {
        if (tool.scope().isWrite()) {
            return true;
        }
        return switch (id(tool)) {
            case "sso_directory_check", "sso_directory_departments", "sso_directory_sample", "logs_info" -> true;
            case "sso_directory_status" -> args != null && args.has("runId");
            case "logs_query" -> args != null && "runtime".equals(args.path("source").stringValue(""));
            default -> false;
        };
    }

    public static boolean allowed(McpToolDefinition tool, int userId, McpAccessPolicy policy, McpGrant grant) {
        if (!grant.tools().contains(tool.name()) || (!grant.allStorages() && !supportsStorageScope(tool))) {
            return false;
        }
        if (!UserConstant.ADMIN_ID.equals(userId)
                && (!personal(tool) || tool.scope().isWrite() && !Boolean.TRUE.equals(policy.allowWrite()))) {
            return false;
        }
        return !Set.of("user_toggle", "storage_toggle").contains(id(tool)) || grant.operations().contains("switch");
    }

}