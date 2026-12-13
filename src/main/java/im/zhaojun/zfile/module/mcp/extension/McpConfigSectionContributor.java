package im.zhaojun.zfile.module.mcp.extension;

import im.zhaojun.zfile.module.mcp.McpInput;
import im.zhaojun.zfile.module.mcp.McpLicenseTier;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

public interface McpConfigSectionContributor {

    List<Section> sections();

    record Section(String name, String description, McpLicenseTier requiredTier, McpInput writableInput,
                   Supplier<JsonNode> read, Consumer<ObjectNode> patch) {

        public Section {
            if (name == null || name.isBlank() || description == null || description.isBlank()) {
                throw new IllegalArgumentException("配置分组名称与描述不能为空");
            }
            Objects.requireNonNull(requiredTier);
            Objects.requireNonNull(writableInput);
            Objects.requireNonNull(read);
            Objects.requireNonNull(patch);
        }

    }

}