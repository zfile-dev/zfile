package im.zhaojun.zfile.module.mcp.tool;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.model.request.QueryDateRange;
import im.zhaojun.zfile.module.mcp.McpProtocolHandler.InvalidArguments;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.mcp.McpInput;
import im.zhaojun.zfile.module.mcp.McpLicenseTier;
import im.zhaojun.zfile.module.mcp.McpScope;
import im.zhaojun.zfile.module.mcp.McpToolAnnotations;
import im.zhaojun.zfile.module.mcp.McpToolDefinition;
import im.zhaojun.zfile.module.mcp.McpToolResult;
import im.zhaojun.zfile.module.storage.context.StorageAccessScope;
import tools.jackson.databind.node.ObjectNode;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * MCP 工具定义构造器与统一响应辅助方法。
 * 写工具须显式区分非破坏性与破坏性操作，不再按工具名后缀猜测。
 */
final class McpToolFactory {

    private McpToolFactory() {
    }

    @FunctionalInterface
    interface ToolHandler {

        Object handle(ObjectNode arguments) throws Exception;

    }

    static McpToolDefinition readTool(String name, String description, McpScope scope, McpInput input,
                                      ToolHandler handler) {
        return readTool(name, description, scope, McpLicenseTier.OPEN_SOURCE, () -> input, handler);
    }

    static McpToolDefinition readTool(String name, String description, McpScope scope, Supplier<McpInput> inputSupplier,
                                      ToolHandler handler) {
        return readTool(name, description, scope, McpLicenseTier.OPEN_SOURCE, inputSupplier, handler);
    }

    static McpToolDefinition readTool(String name, String description, McpScope scope, McpLicenseTier requiredTier,
                                      McpInput input, ToolHandler handler) {
        return readTool(name, description, scope, requiredTier, () -> input, handler);
    }

    static McpToolDefinition readTool(String name, String description, McpScope scope, McpLicenseTier requiredTier,
                                      Supplier<McpInput> inputSupplier, ToolHandler handler) {
        if (scope.isWrite()) {
            throw new IllegalArgumentException("只读工具不能使用写权限分档：" + name);
        }
        return define(name, description, scope, requiredTier, false, inputSupplier, handler);
    }

    static McpToolDefinition writeTool(String name, String description, McpScope scope, McpInput input,
                                       ToolHandler handler) {
        return writeTool(name, description, scope, McpLicenseTier.OPEN_SOURCE, false, () -> input, handler);
    }

    static McpToolDefinition writeTool(String name, String description, McpScope scope, Supplier<McpInput> inputSupplier,
                                       ToolHandler handler) {
        return writeTool(name, description, scope, McpLicenseTier.OPEN_SOURCE, false, inputSupplier, handler);
    }

    static McpToolDefinition writeTool(String name, String description, McpScope scope, McpLicenseTier requiredTier,
                                       McpInput input, ToolHandler handler) {
        return writeTool(name, description, scope, requiredTier, false, () -> input, handler);
    }

    static McpToolDefinition destructiveWriteTool(String name, String description, McpScope scope, McpInput input,
                                                  ToolHandler handler) {
        return writeTool(name, description, scope, McpLicenseTier.OPEN_SOURCE, true, () -> input, handler);
    }

    static McpToolDefinition destructiveWriteTool(String name, String description, McpScope scope,
                                                  McpLicenseTier requiredTier, McpInput input, ToolHandler handler) {
        return writeTool(name, description, scope, requiredTier, true, () -> input, handler);
    }

    private static McpToolDefinition writeTool(String name, String description, McpScope scope,
                                               McpLicenseTier requiredTier, boolean destructive,
                                               Supplier<McpInput> inputSupplier, ToolHandler handler) {
        if (!scope.isWrite()) {
            throw new IllegalArgumentException("写工具必须使用写权限分档：" + name);
        }
        return define(name, description, scope, requiredTier, destructive, inputSupplier, handler);
    }

    private static McpToolDefinition define(String name, String description, McpScope scope,
                                            McpLicenseTier requiredTier, boolean destructive,
                                            Supplier<McpInput> inputSupplier, ToolHandler handler) {
        McpToolAnnotations annotations = new McpToolAnnotations(!scope.isWrite(), destructive);
        return new McpToolDefinition("zfile_" + name, description, () -> inputSupplier.get().schema(), scope,
                requiredTier, annotations, args -> inputSupplier.get().validate(args), arguments -> {
            boolean fileScope = scope == McpScope.FILE_READ || scope == McpScope.FILE_WRITE;
            try (StorageAccessScope ignored = fileScope ? StorageAccessScope.open() : null) {
                Object result = handler.handle(arguments);
                return result instanceof McpToolResult toolResult
                        ? toolResult
                        : new McpToolResult(JsonUtil.toJsonNode(result));
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new BizException(ErrorCode.SYSTEM_ERROR, "执行工具失败", e);
            }
        });
    }

    static Map<String, Object> ok() {
        return Map.of("ok", true);
    }

    static Map<String, Object> idResult(Integer id) {
        return Map.of("id", id);
    }

    static ObjectNode pageResult(List<?> items, long total, boolean hasMore) {
        ObjectNode result = JsonUtil.createObject();
        result.set("items", JsonUtil.toJsonNode(items));
        result.put("total", total);
        result.put("hasMore", hasMore);
        return result;
    }

    static QueryDateRange timeRange(ObjectNode args) {
        return new QueryDateRange(instant(args, "startTime"), instant(args, "endTime"), false);
    }

    private static Instant instant(ObjectNode query, String field) {
        if (!query.has(field)) {
            return null;
        }
        try {
            return OffsetDateTime.parse(query.get(field).stringValue()).toInstant();
        } catch (DateTimeException e) {
            throw new InvalidArguments(field + " 应为带时区的 ISO 8601 时间", e, List.of(field), false);
        }
    }

    static McpInput window(McpInput input, List<String> fields) {
        return input.integer("offset", "默认 0", 0, Integer.MAX_VALUE)
                .integer("limit", "默认 50", 1, 500).choiceArray("fields", null, fields);
    }

    static ObjectNode windowResult(ObjectNode args, List<?> items) {
        int start = Math.min(items.size(), McpInput.optionalInt(args, "offset", 0));
        int end = start + Math.min(items.size() - start, McpInput.optionalInt(args, "limit", 50));
        var page = pageResult(items.subList(start, end), items.size(), end < items.size());
        if (end < items.size()) {
            page.put("nextOffset", end);
        }
        return projectPage(args, page);
    }

    static ObjectNode projectPage(ObjectNode args, ObjectNode page) {
        if (args.has("fields")) {
            var fields = args.get("fields").valueStream().map(node -> node.stringValue()).toList();
            for (var row : page.path("items")) {
                ((ObjectNode) row).retain(fields);
            }
        }
        return page;
    }

    static void project(ObjectNode args, ObjectNode row) {
        if (args.has("fields")) {
            var fields = args.get("fields").valueStream().map(node -> node.stringValue()).toList();
            row.retain(fields);
        }
    }

    static ObjectNode pageResult(Page<?> page) {
        long loaded = (page.getCurrent() - 1) * page.getSize() + page.getRecords().size();
        var result = pageResult(page.getRecords(), page.getTotal(), loaded < page.getTotal());
        if (loaded < page.getTotal()) {
            result.put("nextPage", page.getCurrent() + 1);
        }
        return result;
    }

}