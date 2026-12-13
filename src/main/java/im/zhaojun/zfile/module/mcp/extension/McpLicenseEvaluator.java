package im.zhaojun.zfile.module.mcp.extension;

import im.zhaojun.zfile.module.mcp.McpLicenseTier;

import java.util.List;

public interface McpLicenseEvaluator {

    boolean satisfies(McpLicenseTier tier);

    default List<String> unlockedCapabilities() {
        return List.of();
    }

}