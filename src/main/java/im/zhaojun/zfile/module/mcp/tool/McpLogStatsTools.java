package im.zhaojun.zfile.module.mcp.tool;

import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.log.mapper.LogStatsMapper;
import im.zhaojun.zfile.module.mcp.McpProtocolHandler.InvalidArguments;
import im.zhaojun.zfile.module.mcp.McpToolDefinition;
import im.zhaojun.zfile.module.mcp.extension.McpToolContributor;
import im.zhaojun.zfile.module.user.aspect.LoginLogAdvisor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.node.ObjectNode;

import java.util.Date;
import java.util.List;

import static im.zhaojun.zfile.module.mcp.McpInput.*;
import static im.zhaojun.zfile.module.mcp.McpScope.ADMIN_READ;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.readTool;

@Component
@RequiredArgsConstructor
class McpLogStatsTools implements McpToolContributor {

    private final LogStatsMapper mapper;

    @Override
    public List<McpToolDefinition> tools() {
        return List.of(readTool("logs_stats", "下载事件（排除预览）或登录失败次数。排行降序，趋势按本地时间取最近桶并正序返回",
                ADMIN_READ, input().choice("source", null, "download", "loginFailure")
                        .choice("groupBy", "file 仅下载，username 仅登录", "total", "file", "ip", "username", "day", "hour")
                        .nonBlankString("storageKey", "仅下载")
                        .nonBlankString("startTime", "ISO 8601 带时区，含")
                        .nonBlankString("endTime", "ISO 8601 带时区，不含")
                        .integer("limit", "默认 20", 1, 200).required("source", "groupBy"), this::aggregate));
    }

    private Object aggregate(ObjectNode args) {
        String source = requireString(args, "source");
        String group = requireString(args, "groupBy");
        boolean downloads = source.equals("download");
        if (!downloads && args.has("storageKey")) {
            throw InvalidArguments.invalid("storageKey", "仅下载统计支持 storageKey");
        }
        if ((downloads && group.equals("username")) || (!downloads && group.equals("file"))) {
            throw InvalidArguments.invalid("groupBy", "该日志来源不支持此分组");
        }
        var range = McpToolFactory.timeRange(args);
        int limit = optionalInt(args, "limit", 20);
        var rows = mapper.aggregate(source, group, range.from() == null ? null : Date.from(range.from()),
                range.to() == null ? null : Date.from(range.to()), optionalString(args, "storageKey", null),
                LoginLogAdvisor.DEFAULT_LOGIN_SUCCESS_RESULT, limit + 1);
        var result = JsonUtil.createObject().put("truncated", rows.size() > limit);
        var items = result.putArray("items");
        var selected = rows.subList(0, Math.min(limit, rows.size()));
        for (var row : group.equals("day") || group.equals("hour") ? selected.reversed() : selected) {
            var item = items.addObject();
            row.forEach((key, value) -> item.set(switch (key) {
                case "storage_key" -> "storageKey";
                case "hits" -> "count";
                default -> key;
            }, JsonUtil.toJsonNode(value)));
        }
        return result;
    }

}