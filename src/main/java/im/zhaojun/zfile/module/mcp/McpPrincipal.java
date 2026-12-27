package im.zhaojun.zfile.module.mcp;

public record McpPrincipal(int userId, int keyId, String keyPrefix, int revision) {

    // 任务跨普通编辑继续使用，单次请求仍由 McpKeyService 核对最新版本。
    public boolean sameKey(McpPrincipal other) {
        return other != null && userId == other.userId && keyId == other.keyId && keyPrefix.equals(other.keyPrefix);
    }

    public McpPrincipal(int userId, int keyId, String keyPrefix) {
        this(userId, keyId, keyPrefix, 1);
    }

}