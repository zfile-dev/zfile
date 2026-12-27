package im.zhaojun.zfile.module.mcp;

import im.zhaojun.zfile.core.config.ZFileProperties;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.mcp.extension.McpLicenseEvaluator;
import im.zhaojun.zfile.module.mcp.extension.McpToolContributor;
import im.zhaojun.zfile.module.user.context.UserExecutionContext;
import org.springframework.stereotype.Component;
import tools.jackson.databind.node.ObjectNode;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

@Component
public class McpToolRegistry {

    private final Map<String, McpToolDefinition> tools;

    private final McpLicenseEvaluator licenses;

    private final SystemConfigService configs;

    private final ZFileProperties properties;

    private final McpCallGate gate;

    public McpToolRegistry(List<McpToolContributor> contributors, McpLicenseEvaluator licenses,
                           SystemConfigService configs, ZFileProperties properties, McpCallGate gate) {
        this.gate = java.util.Objects.requireNonNull(gate);
        this.licenses = licenses;
        this.configs = configs;
        this.properties = properties;
        Map<String, McpToolDefinition> definitions = new TreeMap<>();
        for (var contributor : contributors) {
            for (var tool : contributor.tools()) {
                if (definitions.putIfAbsent(tool.name(), tool) != null) {
                    throw new IllegalStateException("重复 MCP 工具：" + tool.name());
                }
            }
        }
        tools = Collections.unmodifiableMap(definitions);
    }

    public List<McpToolDefinition> availableTools(SystemConfigDTO config) {
        if (!Boolean.TRUE.equals(config.getMcpEnabled()) || config.getMcpScopes() == null) {
            return List.of();
        }
        return catalog().stream().filter(tool -> config.getMcpScopes().contains(tool.scope().value()))
                .toList();
    }

    public List<McpToolDefinition> visibleTools(SystemConfigDTO config, McpPrincipal principal) {
        var available = availableTools(config);
        var excluded = gate.excluded(available, principal, config);
        return available.stream().filter(tool -> !excluded.contains(tool.name())).toList();
    }

    public List<McpToolDefinition> catalog() {
        return tools.values().stream().filter(tool -> licenses.satisfies(tool.requiredTier()))
                .filter(tool -> !properties.isDemoSite() || !McpToolPolicy.demoBlocked(tool, null)).toList();
    }

    public List<String> unlockedCapabilities() {
        return licenses.unlockedCapabilities();
    }

    public McpToolDefinition find(String name) {
        return tools.get(name);
    }

    public McpToolResult call(McpToolDefinition tool, McpPrincipal principal, ObjectNode arguments) {
        var context = new McpExecutionContext(tool.name(), principal);
        context.write(!tool.annotations().readOnlyHint());
        return UserExecutionContext.runAs(principal.userId(), () -> context.execute(() -> {
            String outcome = "error";
            try {
                var config = configs.getSystemConfig();
                checkAvailability(tool, config, arguments);
                var input = arguments.deepCopy();
                gate.authorize(context, tool, input, config);
                var result = tool.handler().apply(input);
                if (context.batch() != null && context.batch().failed() > 0) {
                    outcome = result.error() ? "error" : "partial";
                    context.failure(result.error() ? "BATCH_FAILED" : "BATCH_PARTIAL", firstFailure(result));
                } else if (result.error()) {
                    context.failure("TOOL_FAILED", result.value().at("/error/message").stringValue(null));
                } else {
                    outcome = "success";
                }
                return result;
            } catch (McpProtocolHandler.InvalidArguments e) {
                context.failure("-32602", e.getMessage());
                throw e;
            } catch (BizException e) {
                context.failure(e.getCode(), e.getMessage());
                if (e.getHttpStatus() == 403 || e.getHttpStatus() == 401) {
                    outcome = "denied";
                }
                throw e;
            } catch (RuntimeException e) {
                context.failure("-32603", "工具执行时发生内部错误");
                throw e;
            } finally {
                gate.record(context, outcome);
            }
        }));
    }

    private static String firstFailure(McpToolResult result) {
        for (var item : result.value().path("items")) {
            String message = item.at("/error/message").stringValue(null);
            if (message != null && !message.isBlank()) {
                return message;
            }
        }
        return null;
    }

    public void recordInvalidCall(McpPrincipal principal, String message) {
        var context = new McpExecutionContext("unknown", principal);
        context.failure("-32602", message);
        UserExecutionContext.runAs(principal.userId(), () -> context.execute(() -> {
            gate.record(context, "error");
            return null;
        }));
    }

    private void checkAvailability(McpToolDefinition tool, SystemConfigDTO config, ObjectNode arguments) {
        if (!Boolean.TRUE.equals(config.getMcpEnabled())) {
            throw new BizException(ErrorCode.BIZ_FORBIDDEN, "MCP 服务未启用");
        }
        if (!licenses.satisfies(tool.requiredTier())) {
            throw new BizException(ErrorCode.BIZ_FORBIDDEN, "当前授权不支持此工具。请通过已授权域名连接，并确认许可包含此工具。");
        }
        if (config.getMcpScopes() == null || !config.getMcpScopes().contains(tool.scope().value())) {
            throw new BizException(ErrorCode.BIZ_FORBIDDEN, "未启用此工具的功能分档");
        }
        if (properties.isDemoSite() && McpToolPolicy.demoBlocked(tool, arguments)) {
            throw new BizException(ErrorCode.DEMO_SITE_DISABLE_OPERATOR);
        }
    }

}