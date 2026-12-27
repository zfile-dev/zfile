package im.zhaojun.zfile.module.mcp;

import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.monitor.service.BuildInfoProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class McpProtocolHandler {

    static final String VERSION = "2025-06-18";

    static final String PREVIOUS_VERSION = "2025-03-26";

    private static final ObjectReader READER = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS, DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
            .build().reader();

    private final McpToolRegistry registry;

    private final SystemConfigService configs;

    private final BuildInfoProvider build;

    /** 返回 null 表示已接收通知，传输层必须发送空体 202。 */
    public ObjectNode handle(byte[] body, McpPrincipal principal) {
        return handle(body, principal, false);
    }

    public ObjectNode handle(byte[] body, McpPrincipal principal, boolean legacy) {
        JsonNode request;
        try {
            request = READER.readTree(body);
        } catch (JacksonException e) {
            return error(null, -32700, "Parse error");
        }
        if (request == null || request.isMissingNode()) {
            return error(null, -32700, "Parse error");
        }
        JsonNode id = request.get("id");
        if (id != null && !id.isIntegralNumber() && !id.isString()) {
            return error(null, -32600, "Invalid request id");
        }
        JsonNode version = request.path("jsonrpc");
        if (!request.isObject() || !version.isString() || !"2.0".equals(version.stringValue())
                || !request.path("method").isString()) {
            return error(id, -32600, "Invalid request");
        }
        String method = request.get("method").stringValue();
        JsonNode params = request.path("params");
        if (!params.isMissingNode() && !params.isObject()) {
            return error(id, -32602, "Invalid params");
        }
        if (id == null) {
            return method.startsWith("notifications/") ? null : error(null, -32600, "Missing request id");
        }
        try {
            return switch (method) {
                case "initialize" -> initialize(id, params);
                case "ping" -> result(id, JsonUtil.createObject());
                case "tools/list" -> list(id, principal, legacy);
                case "tools/call" -> call(id, params, principal, legacy);
                default -> error(id, -32601, "Method not found");
            };
        } catch (RuntimeException e) {
            log.warn("MCP 请求处理失败，{}", diagnosticStack(e));
            return error(id, -32603, "Internal error");
        }
    }

    private ObjectNode initialize(JsonNode id, JsonNode params) {
        JsonNode version = params.path("protocolVersion");
        if (!version.isMissingNode() && (!version.isString() || version.stringValue().isBlank())) {
            return error(id, -32602, "Invalid protocolVersion");
        }
        ObjectNode init = JsonUtil.createObject();
        init.put("protocolVersion", PREVIOUS_VERSION.equals(version.stringValue("")) ? PREVIOUS_VERSION : VERSION);
        init.putObject("capabilities").putObject("tools");
        init.putObject("serverInfo").put("name", "zfile").put("version", build.get().getVersion());
        return result(id, init);
    }

    private ObjectNode list(JsonNode id, McpPrincipal principal, boolean legacy) {
        ObjectNode list = JsonUtil.createObject();
        var tools = list.putArray("tools");
        for (var tool : registry.visibleTools(configs.getSystemConfig(), principal)) {
            ObjectNode item = tools.addObject();
            item.put("name", tool.name()).put("description", tool.description());
            item.set("inputSchema", tool.inputSchema().get());
            if (!legacy) {
                item.set("outputSchema", tool.outputSchema());
            }
            item.putObject("annotations").put("readOnlyHint", tool.annotations().readOnlyHint())
                    .put("destructiveHint", tool.annotations().destructiveHint());
        }
        return result(id, list);
    }

    private ObjectNode call(JsonNode id, JsonNode params, McpPrincipal principal, boolean legacy) {
        if (!params.path("name").isString() || (params.has("arguments") && !params.get("arguments").isObject())) {
            registry.recordInvalidCall(principal, "工具名称或参数格式无效");
            return error(id, -32602, "Invalid tool name or arguments");
        }
        var tool = registry.find(params.get("name").stringValue());
        if (tool == null) {
            registry.recordInvalidCall(principal, "工具不存在");
            return error(id, -32602, "Unknown tool");
        }
        ObjectNode args = params.has("arguments") ? (ObjectNode) params.get("arguments") : JsonUtil.createObject();
        boolean compact = !legacy && params.path("_meta").path("zfile/structuredOnly").asBoolean(false);
        try {
            McpToolResult executed = registry.call(tool, principal, args);
            JsonNode output = McpOutputSanitizer.sanitize(executed);
            ObjectNode data;
            if (output instanceof ObjectNode object) {
                data = object;
            } else {
                data = JsonUtil.createObject();
                data.set(output.isArray() ? "items" : "value", output);
            }
            if (executed.error() && !data.has("error")) {
                data.set("error", McpErrors.detail("BATCH_FAILED", "全部条目执行失败", false));
            }
            return toolResult(id, data, executed.error(), legacy, compact, executed.imageBase64());
        } catch (InvalidArguments e) {
            var response = error(id, -32602, McpOutputSanitizer.errorMessage(e.getMessage()));
            ((ObjectNode) response.get("error")).set("data", McpErrors.from(e, null));
            return response;
        } catch (BizException e) {
            if (e.getHttpStatus() >= 500 && e.getCause() != null) {
                log.warn("MCP 工具 {} 执行失败，{}", tool.name(), diagnosticStack(e));
            }
            String field = switch (McpToolPolicy.id(tool)) {
                case "visitor_share_read", "visitor_share_files" -> "folderPassword";
                case "file_move", "file_copy", "file_delete" -> null;
                default -> "password";
            };
            return failure(id, e, field, legacy, compact);
        } catch (RuntimeException e) {
            log.warn("MCP 工具 {} 执行失败，{}", tool.name(), diagnosticStack(e));
            return failure(id, e, null, legacy, compact);
        }
    }

    // 驱动异常消息可能包含凭据或完整请求体，只记录异常类型、调用栈与原因链。
    private static String diagnosticStack(Throwable failure) {
        StringBuilder trace = new StringBuilder();
        for (int depth = 0; failure != null && depth < 16; depth++, failure = failure.getCause()) {
            if (depth > 0) {
                trace.append("\nCaused by: ");
            }
            trace.append(failure.getClass().getName());
            for (StackTraceElement frame : failure.getStackTrace()) {
                trace.append("\n\tat ").append(frame);
            }
        }
        return trace.toString();
    }

    private ObjectNode failure(JsonNode id, Exception e, String field, boolean legacy, boolean compact) {
        var data = JsonUtil.createObject();
        data.set("error", McpErrors.from(e, field));
        return toolResult(id, data, true, legacy, compact, null);
    }

    private ObjectNode toolResult(JsonNode id, ObjectNode data, boolean isError, boolean legacy, boolean compact, String image) {
        ObjectNode value = JsonUtil.createObject().put("isError", isError);
        var content = value.putArray("content");
        if (!legacy) {
            value.set("structuredContent", data);
        }
        if (!compact) {
            content.addObject().put("type", "text").put("text", data.toString());
        }
        if (image != null) {
            content.addObject().put("type", "image").put("mimeType", data.get("mimeType").stringValue()).put("data", image);
        }
        return result(id, value);
    }

    private ObjectNode result(JsonNode id, ObjectNode value) {
        ObjectNode response = envelope(id);
        response.set("result", value);
        return response;
    }

    private ObjectNode error(JsonNode id, int code, String message) {
        ObjectNode response = envelope(id);
        var error = response.putObject("error").put("code", code).put("message", message);
        error.set("data", McpErrors.detail(switch (code) {
            case -32700 -> "PARSE_ERROR";
            case -32600 -> "INVALID_REQUEST";
            case -32601 -> "METHOD_NOT_FOUND";
            case -32602 -> "INVALID_PARAMS";
            default -> "INTERNAL_ERROR";
        }, message, false));
        return response;
    }

    private ObjectNode envelope(JsonNode id) {
        ObjectNode response = JsonUtil.createObject().put("jsonrpc", "2.0");
        response.set("id", id);
        return response;
    }

    /** 工具处理器在入参不符合其公开 schema 时抛出。 */
    public static class InvalidArguments extends RuntimeException {

        final List<String> parameters;

        final boolean missing;

        public InvalidArguments(String message) {
            this(message, null);
        }

        public InvalidArguments(String message, Throwable cause) {
            this(message, cause, List.of(), false);
        }

        public InvalidArguments(String message, Throwable cause, List<String> parameters, boolean missing) {
            super(message, cause);
            this.parameters = List.copyOf(parameters);
            this.missing = missing;
        }

        public static InvalidArguments invalid(String path, String message) {
            return new InvalidArguments(message, null, List.of(path), false);
        }

        public static InvalidArguments missing(List<String> paths) {
            return new InvalidArguments("缺少参数 " + String.join(", ", paths), null, paths, true);
        }

    }

}