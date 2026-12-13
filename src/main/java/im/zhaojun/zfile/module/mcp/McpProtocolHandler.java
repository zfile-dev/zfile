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
                case "tools/list" -> list(id);
                case "tools/call" -> call(id, params, principal);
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

    private ObjectNode list(JsonNode id) {
        ObjectNode list = JsonUtil.createObject();
        var tools = list.putArray("tools");
        for (var tool : registry.availableTools(configs.getSystemConfig())) {
            ObjectNode item = tools.addObject();
            item.put("name", tool.name()).put("description", tool.description());
            item.set("inputSchema", tool.inputSchema().get());
            item.putObject("annotations").put("readOnlyHint", tool.annotations().readOnlyHint())
                    .put("destructiveHint", tool.annotations().destructiveHint());
        }
        return result(id, list);
    }

    private ObjectNode call(JsonNode id, JsonNode params, McpPrincipal principal) {
        if (!params.path("name").isString() || (params.has("arguments") && !params.get("arguments").isObject())) {
            return error(id, -32602, "Invalid tool name or arguments");
        }
        var tool = registry.find(params.get("name").stringValue());
        if (tool == null) {
            return error(id, -32602, "Unknown tool");
        }
        ObjectNode args = params.has("arguments") ? (ObjectNode) params.get("arguments") : JsonUtil.createObject();
        try {
            McpToolResult executed = registry.call(tool, principal, args);
            JsonNode output = McpOutputSanitizer.sanitize(executed);
            return toolResult(id, output.isString() ? output.stringValue() : output.toString(), executed.error());
        } catch (InvalidArguments e) {
            return error(id, -32602, McpOutputSanitizer.errorMessage(e.getMessage()));
        } catch (BizException e) {
            if (e.getHttpStatus() >= 500 && e.getCause() != null) {
                log.warn("MCP 工具 {} 执行失败，{}", tool.name(), diagnosticStack(e));
            }
            return toolResult(id, McpOutputSanitizer.errorMessage(e.getMessage()), true);
        } catch (RuntimeException e) {
            log.warn("MCP 工具 {} 执行失败，{}", tool.name(), diagnosticStack(e));
            return toolResult(id, "工具执行失败", true);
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

    private ObjectNode toolResult(JsonNode id, String text, boolean isError) {
        ObjectNode value = JsonUtil.createObject().put("isError", isError);
        value.putArray("content").addObject().put("type", "text").put("text", text);
        return result(id, value);
    }

    private ObjectNode result(JsonNode id, ObjectNode value) {
        ObjectNode response = envelope(id);
        response.set("result", value);
        return response;
    }

    private ObjectNode error(JsonNode id, int code, String message) {
        ObjectNode response = envelope(id);
        response.putObject("error").put("code", code).put("message", message);
        return response;
    }

    private ObjectNode envelope(JsonNode id) {
        ObjectNode response = JsonUtil.createObject().put("jsonrpc", "2.0");
        response.set("id", id);
        return response;
    }

    /** 工具处理器在入参不符合其公开 schema 时抛出。 */
    public static class InvalidArguments extends RuntimeException {

        public InvalidArguments(String message) {
            super(message);
        }

        public InvalidArguments(String message, Throwable cause) {
            super(message, cause);
        }

    }

}