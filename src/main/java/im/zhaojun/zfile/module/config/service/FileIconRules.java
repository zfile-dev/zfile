package im.zhaojun.zfile.module.config.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

final class FileIconRules {

    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    private static final Set<String> ICONS = Set.of(
            "folder", "file", "back", "mount", "root", "apk", "archive", "audio", "bat", "css", "csv", "deb",
            "dll", "doc", "exe", "go", "html", "image", "java", "js", "json", "less", "md", "office", "pdf",
            "php", "ppt", "py", "rb", "rpm", "rust", "script", "sh", "sql", "svg", "three3d", "ts", "tsx",
            "vbs", "video", "vue", "xls", "xml", "yaml");

    private static final Set<String> PARENTS = Set.of("file", "image", "video", "audio", "archive", "office",
            "text", "exe", "three3d", "pdf");

    private static final Set<String> NAVIGATION = Set.of("folder", "mount", "root", "back");

    private static final Pattern EXTENSION = Pattern.compile("[a-z0-9][a-z0-9_+-]{0,31}");

    private static final Pattern HASH = Pattern.compile("[a-f0-9]{64}");

    private FileIconRules() {
    }

    static Set<String> references(String config) {
        if (config.getBytes(StandardCharsets.UTF_8).length > 60 * 1024) {
            throw new BizException(ErrorCode.BIZ_FILE_ICON_TOO_LARGE);
        }
        JsonNode root;
        try {
            root = JSON.readTree(config);
        } catch (JacksonException e) {
            throw new BizException(ErrorCode.BIZ_FILE_ICON_INVALID, e);
        }
        if (root == null || !root.isObject() || root.size() != 3 || !root.path("version").isInt()
                || root.path("version").intValue() != 1 || !root.path("icons").isObject()
                || !root.path("extensions").isObject() || root.get("extensions").size() > 256) {
            throw new BizException(ErrorCode.BIZ_FILE_ICON_INVALID);
        }
        Set<String> hashes = new HashSet<>();
        for (var entry : root.get("icons").properties()) {
            if (!ICONS.contains(entry.getKey()) && !"text".equals(entry.getKey())) {
                throw new BizException(ErrorCode.BIZ_FILE_ICON_INVALID);
            }
            collect(entry.getValue(), hashes, entry.getKey());
        }
        for (var entry : root.get("extensions").properties()) {
            if (!EXTENSION.matcher(entry.getKey()).matches()) {
                throw new BizException(ErrorCode.BIZ_FILE_ICON_INVALID);
            }
            collect(entry.getValue(), hashes, null);
        }
        return hashes;
    }

    private static void collect(JsonNode rule, Set<String> hashes, String icon) {
        boolean extension = icon == null;
        if (!rule.isObject() || rule.has("parent") && (!extension || !rule.get("parent").isString()
                || !PARENTS.contains(rule.get("parent").stringValue()))) {
            throw new BizException(ErrorCode.BIZ_FILE_ICON_INVALID);
        }
        // 只允许子项指向一级分类，不接受链式引用或同时指定独立资源。
        if (rule.has("inherit")) {
            boolean allowed = extension ? rule.has("parent") : !PARENTS.contains(icon) && !NAVIGATION.contains(icon);
            if (!allowed || !rule.get("inherit").isBoolean() || !rule.get("inherit").booleanValue()
                    || rule.size() != (extension ? 2 : 1)) {
                throw new BizException(ErrorCode.BIZ_FILE_ICON_INVALID);
            }
            return;
        }
        if (rule.has("light") == rule.has("builtin")) {
            throw new BizException(ErrorCode.BIZ_FILE_ICON_INVALID);
        }
        for (var entry : rule.properties()) {
            if (!entry.getValue().isString()) {
                throw new BizException(ErrorCode.BIZ_FILE_ICON_INVALID);
            }
            String value = entry.getValue().stringValue();
            boolean valid = switch (entry.getKey()) {
                case "light", "dark" -> {
                    hashes.add(value);
                    yield HASH.matcher(value).matches();
                }
                case "parent" -> true;
                case "builtin" -> ICONS.contains(value);
                default -> false;
            };
            if (!valid) {
                throw new BizException(ErrorCode.BIZ_FILE_ICON_INVALID);
            }
        }
    }

}