package im.zhaojun.zfile.module.mcp;

import cn.hutool.crypto.digest.DigestUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigLoader;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.mcp.extension.McpAuditSettings;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class McpAdminService {

    private final SystemConfigService configs;

    private final McpKeyService keys;

    private final McpToolRegistry registry;

    private final AuditLogService audit;

    private final SystemConfigLoader loader;

    private final McpAuditSettings auditSettings;

    private String revision(SystemConfigDTO current, McpAuditSettings.Config settings) {
        return DigestUtil.sha256Hex(JsonUtil.toJson(new Update(Boolean.TRUE.equals(current.getMcpEnabled()),
                current.getMcpScopes(), McpAccessPolicy.from(current), null, settings)));
    }

    public Config getConfig() {
        var config = configs.getSystemConfig();
        var settings = auditSettings.read(config);
        return new Config(Boolean.TRUE.equals(config.getMcpEnabled()), config.getMcpScopes(), McpEndpointFilter.PATH,
                config.getForceBackendAddress(), registry.availableTools(config).size(),
                registry.unlockedCapabilities(), McpAccessPolicy.from(config), revision(config, settings), settings);
    }

    @Transactional
    public void update(Update request, boolean canManagePersonal) {
        if (request.enabled() == null || request.scopes() == null || !request.scopes().stream().allMatch(McpScope::isValid)
                || request.policy() == null || request.revision() == null || request.revision().isBlank()) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "必须指定服务状态、有效的功能分档、密钥策略和配置版本");
        }
        var policy = request.policy();
        policy.validate();
        var patch = new SystemConfigDTO();
        if (request.audit() != null) {
            auditSettings.apply(request.audit(), patch);
        }
        keys.lock();
        // 锁等待期间缓存可能仍是另一事务提交前的快照，必须对照持久化值。
        var current = loader.loadSystemConfig();
        if (!revision(current, auditSettings.read(current)).equals(request.revision())) {
            throw new BizException(ErrorCode.BIZ_CONFLICT, "MCP 设置已被其他窗口修改，请刷新后核对");
        }
        var previous = McpAccessPolicy.from(current);
        if (!canManagePersonal && !"off".equals(policy.access()) && !policy.equals(previous)) {
            throw new BizException(ErrorCode.BIZ_FORBIDDEN, "开放或修改个人密钥权限需要 Pro 授权");
        }
        var scopes = request.scopes().stream().distinct().toList();
        patch.setMcpEnabled(request.enabled());
        patch.setMcpScopes(scopes);
        patch.setMcpAccessPolicy(policy);
        configs.updateSystemConfig(patch);
        restrictKeys(current, patch);
        audit.success(AuditLogActionEnum.MCP_CONFIG_UPDATE, "MCP", null, null, "更新 MCP 配置",
                Map.of("enabled", request.enabled(), "scopes", scopes, "policy", policy));
    }

    private void restrictKeys(SystemConfigDTO current, SystemConfigDTO next) {
        if (!Boolean.TRUE.equals(current.getMcpEnabled())) {
            return;
        }
        var previous = McpAccessPolicy.from(current);
        var policy = McpAccessPolicy.from(next);
        var removed = EnumSet.noneOf(McpScope.class);
        for (var scope : McpScope.values()) {
            if (current.getMcpScopes() != null && current.getMcpScopes().contains(scope.value())
                    && !next.getMcpScopes().contains(scope.value())) {
                removed.add(scope);
            }
        }
        boolean blockWrite = previous.allowWrite() && !policy.allowWrite() && current.getMcpScopes() != null
                && current.getMcpScopes().contains(McpScope.FILE_WRITE.value());
        if (next.getMcpEnabled() && removed.isEmpty() && !blockWrite
                && previous.access().equals(policy.access()) && previous.users().equals(policy.users())) {
            return;
        }
        for (var key : keys.list(UserConstant.ADMIN_ID)) {
            if (key.isRevoked() || !previous.allows(key.getUserId())) {
                continue;
            }
            if (!next.getMcpEnabled() || !policy.allows(key.getUserId())) {
                keys.invalidate(key.getId());
                continue;
            }
            var lost = removed.clone();
            if (blockWrite && !UserConstant.ADMIN_ID.equals(key.getUserId())) {
                lost.add(McpScope.FILE_WRITE);
            }
            keys.restrict(key.getId(), lost);
        }
    }

    public record Update(Boolean enabled, List<String> scopes, McpAccessPolicy policy, String revision,
                         McpAuditSettings.Config audit) {

    }

    public record Config(boolean enabled, List<String> scopes, String endpointPath, String forceBackendAddress,
                         int availableToolCount, List<String> unlockedCapabilities, McpAccessPolicy policy,
                         String revision, McpAuditSettings.Config audit) {

    }

}