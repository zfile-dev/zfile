package im.zhaojun.zfile.module.mcp;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class McpAdminService {

    private final SystemConfigService configs;

    private final McpKeyService keys;

    private final McpToolRegistry registry;

    private final AuditLogService audit;

    public Config getConfig() {
        var config = configs.getSystemConfig();
        var key = keys.adminKey();
        return new Config(Boolean.TRUE.equals(config.getMcpEnabled()), config.getMcpScopes(), McpEndpointFilter.PATH,
                config.getForceBackendAddress(), key != null, key == null ? null : key.masked(),
                key == null ? null : key.getCreateTime(), key == null ? null : key.getLastUsedTime(),
                registry.availableTools(config).size(), registry.unlockedCapabilities());
    }

    public void update(Update request) {
        if (request.enabled() == null || request.scopes() == null || !request.scopes().stream().allMatch(McpScope::isValid)) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "必须指定 enabled 和有效的 scopes");
        }
        SystemConfigDTO patch = new SystemConfigDTO();
        patch.setMcpEnabled(request.enabled());
        patch.setMcpScopes(request.scopes().stream().distinct().toList());
        configs.updateSystemConfig(patch);
        audit.success(AuditLogActionEnum.MCP_CONFIG_UPDATE, "MCP", null, null, "更新 MCP 配置",
                Map.of("enabled", patch.getMcpEnabled(), "scopes", patch.getMcpScopes()));
    }

    public record Update(Boolean enabled, List<String> scopes) {
    }

    public record Config(boolean enabled, List<String> scopes, String endpointPath, String forceBackendAddress,
                         boolean hasKey, String keyMasked, Date keyCreateTime, Date keyLastUsedTime,
                         int availableToolCount, List<String> unlockedCapabilities) {
    }

}