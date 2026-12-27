package im.zhaojun.zfile.module.mcp;

import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.model.enums.AuditLogResultEnum;
import im.zhaojun.zfile.module.log.service.AuditLogSink;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

@Component
@RequiredArgsConstructor
public class McpCallAudit {

    private static final Pattern KEY = Pattern.compile("zfmcp_[A-Za-z0-9_-]+");

    private final AuditLogSink audit;

    public static String sanitizeText(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String safe = KEY.matcher(LogSanitizer.sanitizeAuditMessage(text)).replaceAll("***");
        return safe.length() > 512 ? safe.substring(0, 511) + "…" : safe;
    }

    public void call(McpExecutionContext context, String outcome) {
        long ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - context.started());
        String tool = context.toolName();
        var detail = JsonUtil.createObject().put("outcome", outcome).put("durationMs", ms);
        if (context.errorCode() != null) {
            detail.put("errorCode", context.errorCode());
            detail.put("errorMessage", context.errorMessage() == null ? "工具执行失败" : context.errorMessage());
        }
        if (context.batch() != null) {
            detail.put("successCount", context.batch().succeeded());
            detail.put("failCount", context.batch().failed());
        }
        if (context.arguments() != null) {
            detail.set("arguments", JsonUtil.parseNode(context.arguments()));
        }
        if (context.target() != null) {
            detail.set("target", JsonUtil.parseNode(context.target()));
        }
        var result = switch (outcome) {
            case "denied", "error", "partial" -> AuditLogResultEnum.FAIL;
            default -> AuditLogResultEnum.SUCCESS;
        };
        audit.recordForceResult(AuditLogActionEnum.MCP_TOOL_CALL, result, "MCP_" + outcome.toUpperCase(java.util.Locale.ROOT),
                context.principal().keyId(), tool, "MCP " + tool + " · " + outcome, detail);
    }

}