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

    public McpToolRegistry(List<McpToolContributor> contributors, McpLicenseEvaluator licenses,
                           SystemConfigService configs, ZFileProperties properties) {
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
        return tools.values().stream().filter(tool -> config.getMcpScopes().contains(tool.scope().value()))
                .filter(tool -> licenses.satisfies(tool.requiredTier())).toList();
    }

    public List<String> unlockedCapabilities() {
        return licenses.unlockedCapabilities();
    }

    public McpToolDefinition find(String name) {
        return tools.get(name);
    }

    public McpToolResult call(McpToolDefinition tool, McpPrincipal principal, ObjectNode arguments) {
        SystemConfigDTO config = configs.getSystemConfig();
        if (!Boolean.TRUE.equals(config.getMcpEnabled())) {
            throw new BizException(ErrorCode.BIZ_FORBIDDEN, "MCP 服务未启用");
        }
        if (!licenses.satisfies(tool.requiredTier())) {
            throw new BizException(ErrorCode.BIZ_FORBIDDEN, "当前授权不支持此工具。请通过已授权域名连接，并确认许可包含此工具。");
        }
        if (config.getMcpScopes() == null || !config.getMcpScopes().contains(tool.scope().value())) {
            throw new BizException(ErrorCode.BIZ_FORBIDDEN, "未启用此工具的功能分档");
        }
        if (tool.scope().isWrite() && properties.isDemoSite()) {
            throw new BizException(ErrorCode.DEMO_SITE_DISABLE_OPERATOR);
        }
        var context = new McpExecutionContext(tool.name(), principal.keyPrefix());
        return UserExecutionContext.runAs(principal.userId(), () -> context.execute(() -> tool.handler().apply(arguments)));
    }

}