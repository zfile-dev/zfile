package im.zhaojun.zfile.module.mcp.tool;

import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.diagnostic.model.request.SystemDiagnosticRequest;
import im.zhaojun.zfile.module.diagnostic.model.request.SystemDiagnosticRetryRequest;
import im.zhaojun.zfile.module.diagnostic.model.result.SystemDiagnosticResult;
import im.zhaojun.zfile.module.diagnostic.service.SystemDiagnosticTaskService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.service.LogFileService;
import im.zhaojun.zfile.module.log.service.LogLevelService;
import im.zhaojun.zfile.module.mcp.McpProtocolHandler.InvalidArguments;
import im.zhaojun.zfile.module.mcp.McpToolDefinition;
import im.zhaojun.zfile.module.mcp.extension.McpToolContributor;
import im.zhaojun.zfile.module.monitor.model.enums.MonitorTrendRange;
import im.zhaojun.zfile.module.monitor.service.SystemMonitorService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.Map;

import static im.zhaojun.zfile.module.mcp.McpInput.*;
import static im.zhaojun.zfile.module.mcp.McpScope.ADMIN_READ;
import static im.zhaojun.zfile.module.mcp.McpScope.ADMIN_WRITE;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.*;

@Component
@RequiredArgsConstructor
class McpOperationsTools implements McpToolContributor {

    private final SystemMonitorService monitor;

    private final SystemDiagnosticTaskService diagnostics;

    private final AuditLogService audit;

    private final LogFileService files;

    private final LogLevelService levels;

    private final McpRequestBinding binding;

    @Override
    public List<McpToolDefinition> tools() {
        return List.of(
                readTool("system_monitor", "默认读取 CPU、内存、进程与网络快照；指定范围时读取历史趋势",
                        ADMIN_READ, input().choice("range", "趋势时间范围", "recent", "1h", "6h", "24h", "all")
                                .nonBlankString("startTime", "ISO 8601 带时区，含，与 range 互斥")
                                .nonBlankString("endTime", "同 startTime，不含"),
                        this::monitor),
                writeTool("system_diagnostic_run", "启动、重试指定项或停止当前管理员的系统诊断。重新启动会停止上次未完成任务",
                        ADMIN_WRITE, input().choice("action", "操作", "start", "retry", "cancel")
                                .nonBlankString("taskId", "重试或停止时必填")
                                .stringArray("keys", "重试时提供要重新检测的诊断项 key")
                                .required("action"), this::run),
                readTool("system_diagnostic_status", "查询当前管理员的系统诊断进度、异常和建议，并续期任务",
                        ADMIN_READ, input().nonBlankString("taskId", "诊断任务 ID").required("taskId"),
                        a -> result(diagnostics.progress(requireString(a, "taskId")))),
                readTool("logs_info", "查看可查询的运行日志文件、记录器级别和临时调整的恢复时间",
                        ADMIN_READ, input(), a -> Map.of("files", files.listFiles(), "logging", levels.list())),
                writeTool("logs_level_set", "临时调整现有日志记录器，1 至 60 分钟后恢复原级别",
                        ADMIN_WRITE, input().nonBlankString("logger", "zfile_logs_info 中的记录器名称")
                                .choice("level", "临时级别", "TRACE", "DEBUG", "INFO", "WARN", "ERROR", "OFF")
                                .integer("durationMinutes", "有效期（分钟）", 1, 60)
                                .required("logger", "level", "durationMinutes"),
                        a -> levels.temporary(requireString(a, "logger"), requireString(a, "level"),
                                requireInt(a, "durationMinutes"))));
    }

    private Object monitor(ObjectNode args) {
        if (args.has("startTime") || args.has("endTime")) {
            rejectUnexpectedFields(args, "startTime", "endTime");
            var range = McpToolFactory.timeRange(args);
            return monitor.getTrend(range.from() == null ? null : range.from().toEpochMilli(),
                    range.to() == null ? null : range.to().toEpochMilli() - 1);
        }
        return args.has("range") ? monitor.getTrend(MonitorTrendRange.fromValue(requireString(args, "range")))
                : monitor.getMonitorInfo();
    }

    private Object run(ObjectNode args) {
        SystemDiagnosticResult snapshot;
        AuditLogActionEnum action;
        switch (requireString(args, "action")) {
            case "start" -> {
                rejectUnexpectedFields(args, "action");
                snapshot = diagnostics.start(new SystemDiagnosticRequest());
                action = AuditLogActionEnum.DIAGNOSTIC_START;
            }
            case "cancel" -> {
                rejectUnexpectedFields(args, "action", "taskId");
                snapshot = diagnostics.cancel(requireString(args, "taskId"));
                action = AuditLogActionEnum.DIAGNOSTIC_CANCEL;
            }
            case "retry" -> {
                var request = binding.validated(args.deepCopy().without("action"), SystemDiagnosticRetryRequest.class);
                if (request.getKeys() == null || request.getKeys().isEmpty() || request.getKeys().stream().anyMatch(String::isBlank)) {
                    throw new InvalidArguments("重试时请明确指定诊断项 keys");
                }
                snapshot = diagnostics.retry(request);
                action = AuditLogActionEnum.DIAGNOSTIC_RETRY;
            }
            default -> throw new InvalidArguments("不支持的诊断操作");
        }
        audit.success(action, "DIAGNOSTIC", snapshot.getTaskId(), snapshot.getTaskId(), "系统诊断",
                Map.of("totalCount", snapshot.getTotalCount(), "finishedCount", snapshot.getFinishedCount(),
                        "failedCount", snapshot.getFailedCount()));
        return result(snapshot);
    }

    private JsonNode result(SystemDiagnosticResult snapshot) {
        var node = JsonUtil.toJsonNode(snapshot);
        for (JsonNode item : node.path("items")) {
            if (item instanceof ObjectNode row && row.path("message").isString()) {
                row.put("message", LogSanitizer.sanitizeUrlQuery(row.get("message").stringValue()));
            }
            if (item.path("details") instanceof ObjectNode details) {
                for (String key : List.copyOf(details.propertyNames())) {
                    if (details.get(key).isString()) {
                        details.put(key, LogSanitizer.sanitizeUrlQuery(details.get(key).stringValue()));
                    }
                }
            }
        }
        return node;
    }

}