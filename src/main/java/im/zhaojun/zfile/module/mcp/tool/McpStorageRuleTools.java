package im.zhaojun.zfile.module.mcp.tool;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.filter.model.entity.FilterConfig;
import im.zhaojun.zfile.module.filter.service.FilterConfigService;
import im.zhaojun.zfile.module.mcp.McpInput;
import im.zhaojun.zfile.module.mcp.McpProtocolHandler.InvalidArguments;
import im.zhaojun.zfile.module.mcp.McpToolDefinition;
import im.zhaojun.zfile.module.mcp.extension.McpToolContributor;
import im.zhaojun.zfile.module.password.model.entity.PasswordConfig;
import im.zhaojun.zfile.module.password.service.PasswordConfigCommandService;
import im.zhaojun.zfile.module.password.service.PasswordConfigQueryService;
import im.zhaojun.zfile.module.readme.model.entity.ReadmeConfig;
import im.zhaojun.zfile.module.readme.service.ReadmeConfigService;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;

import static im.zhaojun.zfile.module.mcp.McpInput.input;
import static im.zhaojun.zfile.module.mcp.McpInput.requireInt;
import static im.zhaojun.zfile.module.mcp.McpInput.requireString;
import static im.zhaojun.zfile.module.mcp.McpInput.titled;
import static im.zhaojun.zfile.module.mcp.McpScope.ADMIN_READ;
import static im.zhaojun.zfile.module.mcp.McpScope.ADMIN_WRITE;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.destructiveWriteTool;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.readTool;

/**
 * 存储源过滤规则、密码规则与目录文档（README）规则管理工具。
 */
@Component
@RequiredArgsConstructor
class McpStorageRuleTools implements McpToolContributor {

    private static final List<String> FILTER_MATCH_MODES = List.of(
            "FOLDER_ONLY", "FOLDER_AND_CHILDREN", "FOLDER_AND_DESCENDANTS",
            "FOLDER_NAME_CONTAINS", "FILE_EXTENSION", "CUSTOM_GLOB");

    private static final List<String> FOLDER_MATCH_MODES = List.of(
            "ROOT_ONLY", "FOLDER_ONLY", "FOLDER_AND_CHILDREN", "FOLDER_AND_DESCENDANTS",
            "FOLDER_NAME_CONTAINS", "CUSTOM_GLOB");

    private static final McpInput FILTER_RULE_INPUT = titled("filterRule")
            .integer("id", null, 1, Integer.MAX_VALUE)
            .integer("storageId", null, 1, Integer.MAX_VALUE)
            .string("expression", "过滤表达式（如 /*.png）")
            .string("description", null)
            .choice("mode", "隐藏模式", "hidden", "inaccessible", "disable_download")
            .choice("matchMode", null, FILTER_MATCH_MODES)
            .string("matchTarget", "匹配目标路径或关键词")
            .string("effectiveStartTime", "东八区 yyyy-MM-dd HH:mm:ss")
            .string("effectiveEndTime", "同 effectiveStartTime")
            .allowNull("effectiveStartTime", "effectiveEndTime");

    private static final McpInput PASSWORD_RULE_INPUT = passwordRuleInput()
            .string("password", "目录密码；新规则必填，已有规则省略时保留原密码");

    private static final McpInput PASSWORD_PREVIEW_INPUT = passwordRuleInput();

    private static McpInput passwordRuleInput() {
        return titled("passwordRule")
                .integer("id", "已有规则 ID；保留原密码时传入 id 并省略 password", 1, Integer.MAX_VALUE)
                .integer("storageId", null, 1, Integer.MAX_VALUE)
                .string("expression", "目录匹配表达式")
                .bool("passwordConfigured", "只读状态，回传时忽略")
                .string("description", null)
                .choice("matchMode", null, FOLDER_MATCH_MODES)
                .string("matchTarget", "匹配目标路径或关键词")
                .string("effectiveStartTime", "东八区 yyyy-MM-dd HH:mm:ss")
                .string("effectiveEndTime", "同 effectiveStartTime")
                .allowNull("effectiveStartTime", "effectiveEndTime");
    }

    private static final McpInput README_RULE_INPUT = titled("readmeRule")
            .integer("id", null, 1, Integer.MAX_VALUE)
            .integer("storageId", null, 1, Integer.MAX_VALUE)
            .string("expression", "路径匹配表达式")
            .string("description", null)
            .string("readmeText", "Markdown 文档内容")
            .choice("pathMode", "路径模式", "relative", "absolute")
            .choice("displayMode", "展示位置", "top", "bottom", "dialog")
            .choice("matchMode", null, FOLDER_MATCH_MODES)
            .string("matchTarget", "匹配目标路径或关键词")
            .string("effectiveStartTime", "东八区 yyyy-MM-dd HH:mm:ss")
            .string("effectiveEndTime", "同 effectiveStartTime")
            .allowNull("effectiveStartTime", "effectiveEndTime");

    private final FilterConfigService filterConfigService;

    private final PasswordConfigQueryService passwordConfigQueryService;

    private final PasswordConfigCommandService passwordConfigCommandService;

    private final ReadmeConfigService readmeConfigService;

    private final StorageSourceService storageSourceService;

    private final McpRequestBinding requestBinding;

    private final McpStorageRulePreview preview;

    @Override
    public List<McpToolDefinition> tools() {
        return List.of(
                readTool("storage_rules_get", "读取指定存储源的过滤、密码或 README 规则列表",
                        ADMIN_READ, input()
                                .integer("storageId", null, 1, Integer.MAX_VALUE)
                                .choice("type", null, "filter", "password", "readme")
                                .required("storageId", "type"),
                        this::getRules),
                readTool("storage_rules_preview", "预览存储规则，命中下标从 0 开始，truncated 表示未列全",
                        ADMIN_READ, input()
                                .integer("storageId", null, 1, Integer.MAX_VALUE)
                                .choice("type", null, "filter", "password", "readme")
                                .integer("userId", "须有授权", 1, Integer.MAX_VALUE)
                                .nonBlankString("path", "相对用户授权根的目录，默认 /")
                                .nonBlankString("at", "东八区 yyyy-MM-dd HH:mm:ss")
                                .objectArray("rules", "省略用已保存规则，[] 模拟清空", input()
                                        .string("expression", "表达式或用 matchMode + matchTarget")
                                        .choice("matchMode", "FILE_EXTENSION 仅 filter，ROOT_ONLY 仅目录",
                                                "ROOT_ONLY", "FOLDER_ONLY", "FOLDER_AND_CHILDREN", "FOLDER_AND_DESCENDANTS",
                                                "FOLDER_NAME_CONTAINS", "FILE_EXTENSION", "CUSTOM_GLOB")
                                        .string("matchTarget", null)
                                        .choice("mode", "仅 filter", "hidden", "inaccessible", "disable_download")
                                        .choice("pathMode", "仅 readme", "relative", "absolute")
                                        .choice("displayMode", "仅 readme", "top", "bottom", "dialog")
                                        .string("readmeText", "仅 readme")
                                        .string("effectiveStartTime", "同 at")
                                        .string("effectiveEndTime", "同 at")
                                        .allowNull("effectiveStartTime", "effectiveEndTime"))
                                .required("storageId", "type", "userId")
                                .validateBranch(args -> validateRules(args, true)),
                        this::previewRules),
                destructiveWriteTool("storage_rules_replace",
                        "整组替换存储源的指定类型规则（传空数组将清空）。密码规则传入已有 id 且省略 password 时保留原密码",
                        ADMIN_WRITE, input()
                                .integer("storageId", null, 1, Integer.MAX_VALUE)
                                .choice("type", null, "filter", "password", "readme")
                                .anyOfObjectArray("rules", "新的完整规则列表，按 type 对应各规则结构",
                                        List.of(FILTER_RULE_INPUT, PASSWORD_RULE_INPUT, README_RULE_INPUT))
                                .required("storageId", "type", "rules")
                                .validateBranch(args -> validateRules(args, false)),
                        this::replaceRules));
    }

    private Object getRules(ObjectNode arguments) {
        int storageId = requireInt(arguments, "storageId");
        return switch (requireString(arguments, "type")) {
            case "filter" -> filterConfigService.findByStorageId(storageId);
            case "readme" -> readmeConfigService.findByStorageId(storageId);
            default -> passwordRules(passwordConfigQueryService.findByStorageId(storageId));
        };
    }

    private static void validateRules(ObjectNode arguments, boolean preview) {
        int storageId = requireInt(arguments, "storageId");
        McpInput schema = switch (requireString(arguments, "type")) {
            case "filter" -> FILTER_RULE_INPUT;
            case "readme" -> README_RULE_INPUT;
            default -> preview ? PASSWORD_PREVIEW_INPUT : PASSWORD_RULE_INPUT;
        };
        int index = 0;
        for (JsonNode rule : arguments.path("rules")) {
            var item = (ObjectNode) rule;
            schema.validate(item, "rules[" + index + "]");
            if (item.hasNonNull("storageId") && item.get("storageId").intValue() != storageId) {
                throw new InvalidArguments("rules[" + index + "].storageId 与目标存储源不一致");
            }
            index++;
        }
    }

    private Object previewRules(ObjectNode arguments) {
        int storageId = requireInt(arguments, "storageId");
        String type = requireString(arguments, "type");
        ObjectNode request = arguments.deepCopy().without(List.of("type", "storageId"));
        if (!arguments.has("rules")) {
            // 预览服务会补齐匹配字段，只处理副本，避免改动缓存中的已保存规则。
            request.set("rules", JsonUtil.toJsonNode(getRules(arguments)));
        }
        if ("password".equals(type)) {
            request.get("rules").forEach(rule -> ((ObjectNode) rule).remove("passwordConfigured"));
        }
        return preview.evaluate(storageId, type, request);
    }

    private Object replaceRules(ObjectNode arguments) {
        int storageId = requireInt(arguments, "storageId");
        if (storageSourceService.findById(storageId) == null) {
            throw new BizException(ErrorCode.BIZ_STORAGE_NOT_FOUND);
        }
        JsonNode rulesNode = arguments.get("rules");
        return switch (requireString(arguments, "type")) {
            case "filter" -> {
                filterConfigService.batchSave(storageId, bindRules(rulesNode, FilterConfig.class));
                yield filterConfigService.findByStorageId(storageId);
            }
            case "readme" -> {
                readmeConfigService.batchSave(storageId, bindRules(rulesNode, ReadmeConfig.class));
                yield readmeConfigService.findByStorageId(storageId);
            }
            default -> passwordRules(passwordConfigCommandService.replacePreservingPasswords(
                    storageId, bindRules(rulesNode, PasswordConfig.class)));
        };
    }

    private JsonNode passwordRules(List<PasswordConfig> rules) {
        var result = JsonUtil.createArray();
        for (var rule : rules) {
            ObjectNode item = (ObjectNode) JsonUtil.toJsonNode(rule);
            item.remove("password");
            item.properties().removeIf(entry -> entry.getValue().isNull());
            item.put("passwordConfigured", rule.getPassword() != null && !rule.getPassword().isEmpty());
            result.add(item);
        }
        return result;
    }

    private <T> List<T> bindRules(JsonNode rulesNode, Class<T> ruleType) {
        List<T> result = new ArrayList<>(rulesNode.size());
        for (int i = 0; i < rulesNode.size(); i++) {
            String itemPath = "rules[" + i + "]";
            ObjectNode item = (ObjectNode) rulesNode.get(i);
            if (ruleType == PasswordConfig.class) {
                item = item.deepCopy().without("passwordConfigured");
            }
            result.add(requestBinding.validated(item, ruleType, itemPath));
        }
        return result;
    }

}