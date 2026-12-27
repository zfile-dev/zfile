package im.zhaojun.zfile.module.mcp;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;

import java.io.Serializable;
import java.util.List;
import java.util.Set;

public record McpAccessPolicy(String access, List<Integer> users, int limit, int days,
                              Boolean allowWrite) implements Serializable {

    public static final McpAccessPolicy DEFAULT = new McpAccessPolicy("off", List.of(), 3, 90, false);

    public static McpAccessPolicy from(SystemConfigDTO config) {
        var policy = config.getMcpAccessPolicy();
        return policy == null ? DEFAULT : policy;
    }

    public void validate() {
        if (access == null || !Set.of("off", "selected", "all").contains(access)
                || users == null || users.stream().anyMatch(id -> id == null || id < 3)
                || users.size() != users.stream().distinct().count()
                || ("selected".equals(access) && users.isEmpty())
                || limit < 1 || limit > 100 || days < 1 || days > 3650 || allowWrite == null) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "MCP 个人密钥策略无效");
        }
    }

    public boolean allows(int userId) {
        return UserConstant.ADMIN_ID.equals(userId) || userId >= 3 &&
                ("all".equals(access) || "selected".equals(access) && users.contains(userId));
    }

}