package im.zhaojun.zfile.module.mcp;

import im.zhaojun.zfile.core.util.json.JsonUtil;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.net.URI;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** 调用审计只记录白名单摘要，不序列化整个请求或驱动配置。 */
public final class McpCallSummary {

    private static final List<String> FIELDS = List.of(
            "storageKey", "storageId", "storageSourceId", "id", "fromId", "toUsername", "userId", "favoriteId", "templateId",
            "path", "name", "newName", "targetPath", "fullPath", "sharePath", "type", "fileType", "groupBy", "scope", "section",
            "capability", "grantMode", "operation", "enable", "enableAccess", "conflictStrategy", "expireDate",
            "permanent", "expireTime", "ignoreFolderPassword", "source", "logger", "level", "durationMinutes",
            "page", "limit", "beforeId", "maxBytes", "maxLines", "startLine", "startTime", "endTime",
            "async", "searchMode", "waitMillis", "orderBy", "orderDirection",
            "mode", "service", "providerId", "runId", "previewId", "size", "offset", "enabled", "hour", "loginPolicy",
            "usernameField", "displayNameField", "action", "taskId", "fileKey", "probeUsername",
            "toName", "toKey", "toNickname", "shareType", "templateType", "recipient", "ttlSeconds",
            "maxMemoryMb", "refreshIntervalSeconds", "defaultTtlSeconds", "clearOldCache", "thumbnailEnabled",
            "thumbnailMaxEdge", "thumbnailMaxConcurrency", "thumbnailCacheMaxSizeMb", "thumbnailTimeoutSeconds",
            "thumbnailImageMinSizeKb", "thumbnailImageMaxSizeMb", "thumbnailPdfMaxSizeMb", "thumbnailVideoSeekPercent",
            "thumbnailVideoMaxResolution", "version", "applyToRename", "checkPathChildrenOnFolderOperations",
            "checkInaccessibleChildrenOnDelete", "checkUploadChildrenOnMoveRename", "checkUploadChildrenOnCopy");

    private static final List<String> ARRAYS = List.of(
            "ids", "userIds", "storageIds", "targetStorageIds", "permissions", "nameList", "targetNameList",
            "deleteItems", "shareEntries", "items", "grants", "userPermissionList", "departmentIds", "keys", "rules", "paths", "shareKeys", "thumbnailFormats");

    private static final List<String> ROW_FIELDS = List.of(
            "path", "name", "id", "userId", "storageId", "storageSourceId", "enable", "type", "rootPath", "targetPath",
            "ruleKind", "decision", "viewMode", "objectType", "pathMatchType", "scopeType", "enabled", "priority");

    private static final Set<String> SERVICE_ADDRESSES = Set.of(
            "onlyOfficeUrl", "onlyOfficeCallbackBaseUrl", "kkFileViewUrl", "frontDomain", "forceBackendAddress");

    private McpCallSummary() {
    }

    public static String summary(ObjectNode args) {
        var summary = JsonUtil.createObject();
        for (String key : FIELDS) {
            scalar(args, summary, key);
        }
        if (args.path("query").isObject()) {
            var query = args.get("query");
            var filter = summary.putObject("query");
            for (String key : List.of("page", "limit", "beforeId", "offset", "startTime", "endTime", "type",
                    "action", "result", "actorId", "storageKey", "fileKey")) {
                scalar(query, filter, key);
            }
            for (String key : List.of("searchDate", "types", "actions", "downloadType", "fields")) {
                array(query, filter, key);
            }
        }
        if (args.has("url")) {
            summary.put("url", destination(args.path("url").stringValue("")));
        }
        if (args.path("item").isObject()) {
            row(args.get("item"), summary.putObject("item"));
        }
        var fields = args.path("fields");
        if (fields.isArray()) {
            array(args, summary, "fields");
        } else if (fields.isObject()) {
            var changed = summary.putObject("fields");
            for (String name : new TreeSet<>(fields.propertyNames())) {
                if (Set.of("enable", "username", "name", "mountPath", "loginPolicy", "type", "enabled",
                        "protocol", "skipCertificateVerification", "serverAddress").contains(name)) {
                    scalar(fields, changed, name);
                } else if (SERVICE_ADDRESSES.contains(name)) {
                    changed.put(name, destination(fields.get(name).stringValue("")));
                } else if (name.equals("userStorageSourceList") || name.equals("defaultPermissions")) {
                    array(fields, changed, name);
                } else {
                    changed.put(name, "变更");
                }
            }
        }
        if (args.has("fromId") && args.has("toUsername")) {
            summary.put("passwordMode", args.path("toPassword").stringValue("").isEmpty() ? "沿用源用户" : "指定新密码");
        }
        if (args.path("parameters").isObject()) {
            driverParameters(args.get("parameters"), summary.putObject("parameters"));
        }
        if (args.has("text")) {
            summary.put("characters", args.get("text").stringValue("").length());
        }
        if (args.path("permission").isObject()) {
            var flags = summary.putObject("permission");
            for (String key : List.of("preview", "download", "batchDownload", "packageDownload")) {
                scalar(args.get("permission"), flags, key);
            }
        }
        for (String key : ARRAYS) {
            array(args, summary, key);
        }
        if (args.has("shareKey")) {
            summary.put("shareKey", "指定分享");
        }
        return summary.toString();
    }

    private static void driverParameters(JsonNode parameters, ObjectNode changed) {
        for (String key : List.of("url", "host", "endPoint", "domain", "proxyDomain", "redirectUri", "cloudDrive2PublicUrl")) {
            if (parameters.has(key)) {
                changed.put(key, destination(parameters.get(key).stringValue("")));
            }
        }
        for (String key : List.of("port", "proxyId", "verifyHostKey", "requireSigning", "requireEncryption",
                "ftpProtocol", "endPointScheme", "connectTimeoutSecond", "readTimeoutSecond")) {
            scalar(parameters, changed, key);
        }
        for (String key : List.of("basePath", "filePath", "region", "bucketName", "username", "password",
                "privateKey", "passphrase", "hostKey", "accessToken", "refreshToken", "accessKey", "secretKey",
                "clientId", "clientSecret", "token", "authType", "authDomain")) {
            if (parameters.has(key)) {
                changed.put(key, "变更");
            }
        }
        if (parameters.size() > changed.size()) {
            changed.put("otherCount", parameters.size() - changed.size());
        }
    }

    private static String destination(String value) {
        try {
            var uri = URI.create(value.contains("://") ? value : "//" + value);
            if (uri.getHost() != null) {
                String scheme = uri.getScheme() == null ? "" : clean(uri.getScheme()) + "://";
                return scheme + clean(uri.getHost()) + (uri.getPort() < 0 ? "" : ":" + uri.getPort());
            }
        } catch (IllegalArgumentException ignored) {
            // 无法可靠区分地址和凭据时不展示原值。
        }
        return "[已隐藏]";
    }

    private static void array(JsonNode args, ObjectNode summary, String key) {
        var node = args.path(key);
        if (!node.isArray()) {
            return;
        }
        summary.put(key + "Count", node.size());
        if ("shareKeys".equals(key)) {
            return;
        }
        if ("deleteItems".equals(key)) {
            int folders = 0;
            for (var entry : node) {
                if ("FOLDER".equals(entry.path("type").stringValue(""))) {
                    folders++;
                }
            }
            summary.put("deleteFolderCount", folders);
        }
        var values = summary.putArray(key);
        for (var entry : node) {
            if (values.size() >= 30) {
                break;
            }
            if (entry.isObject() && !"userIds".equals(key)) {
                var item = values.addObject();
                row(entry, item);
                if ("userPermissionList".equals(key) || "userStorageSourceList".equals(key)) {
                    array(entry, item, "permissions");
                    scalar(entry, item, "proxyLimitSpeed");
                    scalar(entry, item, "proxyUploadLimitSpeed");
                }
            } else if (entry.isIntegralNumber()) {
                values.add(entry);
            } else if (entry.isString()) {
                values.add(clean(entry.stringValue()));
            }
        }
    }

    private static void row(JsonNode entry, ObjectNode item) {
        for (String name : ROW_FIELDS) {
            scalar(entry, item, name);
        }
        if (entry.has("scopeType")) {
            array(entry, item, "userIds");
        }
    }

    private static void scalar(JsonNode parent, ObjectNode output, String key) {
        var value = parent.path(key);
        if (value.isString()) {
            output.put(key, clean(value.stringValue()));
        } else if (value.isBoolean() || value.isIntegralNumber()) {
            output.set(key, value);
        }
    }

    private static String clean(String value) {
        if (value.contains("://") || value.contains("?") || value.contains("zfmcp_")) {
            return "[已隐藏]";
        }
        var sanitized = McpOutputSanitizer.errorMessage(value);
        return sanitized.length() > 240 ? sanitized.substring(0, 240) + "…" : sanitized;
    }

}