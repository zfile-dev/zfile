package im.zhaojun.zfile.module.mcp;

import tools.jackson.databind.node.ObjectNode;

import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;

public record McpToolDefinition(String name, String description, Supplier<ObjectNode> inputSchema,
                                McpScope scope, McpLicenseTier requiredTier, McpToolAnnotations annotations,
                                Function<ObjectNode, McpToolResult> handler) {

    public McpToolDefinition {
        if (name == null || name.isBlank() || description == null || description.isBlank()) {
            throw new IllegalArgumentException("工具名称与描述不能为空");
        }
        Objects.requireNonNull(inputSchema);
        Objects.requireNonNull(scope);
        Objects.requireNonNull(requiredTier);
        Objects.requireNonNull(annotations);
        Objects.requireNonNull(handler);
    }
}