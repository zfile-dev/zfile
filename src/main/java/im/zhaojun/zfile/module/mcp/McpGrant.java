package im.zhaojun.zfile.module.mcp;

import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.mcp.model.entity.McpKey;

import java.util.Set;

public record McpGrant(Set<String> tools, Set<String> operations, boolean allStorages, Set<Integer> storageIds) {

    public static final McpGrant NONE = new McpGrant(Set.of(), Set.of(), false, Set.of());

    public static McpGrant of(McpKey key) {
        return key.getGrantJson() == null ? NONE : JsonUtil.parseObject(key.getGrantJson(), McpGrant.class);
    }

    public boolean covers(Integer storageId) {
        return storageId != null && (allStorages || storageIds.contains(storageId));
    }

}