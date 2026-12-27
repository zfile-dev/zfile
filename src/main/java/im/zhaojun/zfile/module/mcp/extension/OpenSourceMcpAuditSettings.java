package im.zhaojun.zfile.module.mcp.extension;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import org.springframework.stereotype.Component;

@Component
public class OpenSourceMcpAuditSettings implements McpAuditSettings {

    @Override
    public Config read(SystemConfigDTO config) {
        return null;
    }

    @Override
    public void apply(Config request, SystemConfigDTO patch) {
        throw new BizException(ErrorCode.BIZ_FORBIDDEN);
    }

}