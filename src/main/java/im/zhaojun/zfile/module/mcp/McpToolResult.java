package im.zhaojun.zfile.module.mcp;

import tools.jackson.databind.JsonNode;

import java.util.Objects;
import java.util.Set;

/** 豁免项为本次结果中的精确 JSON Pointer，适用于分享提取码。 */
public record McpToolResult(JsonNode value, Set<String> exemptPaths, boolean error, String imageBase64) {

    public McpToolResult(JsonNode value, Set<String> exemptPaths, boolean error) {
        this(value, exemptPaths, error, null);
    }

    public McpToolResult {
        Objects.requireNonNull(value);
        exemptPaths = Set.copyOf(exemptPaths);
    }

    public McpToolResult(JsonNode value, Set<String> exemptPaths) {
        this(value, exemptPaths, false);
    }

    public McpToolResult(JsonNode value) {
        this(value, Set.of());
    }
}