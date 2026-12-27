package im.zhaojun.zfile.module.mcp.extension;

import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;

public interface McpAuditSettings {

    record Config(String mode, Integer retentionDays) {

    }

    Config read(SystemConfigDTO config);

    void apply(Config request, SystemConfigDTO patch);

}