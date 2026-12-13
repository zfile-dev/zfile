package im.zhaojun.zfile.module.mcp.extension;

import im.zhaojun.zfile.module.mcp.McpInput;
import im.zhaojun.zfile.module.mcp.McpLicenseTier;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;

public interface McpLogSourceContributor {

    List<Source> sources();

    record Source(String name, String description, McpLicenseTier requiredTier, McpInput queryInput,
                  Function<ObjectNode, JsonNode> query) {

        public Source {
            if (name == null || name.isBlank() || description == null || description.isBlank()) {
                throw new IllegalArgumentException("日志来源名称与描述不能为空");
            }
            Objects.requireNonNull(requiredTier);
            Objects.requireNonNull(query);
        }

    }

}