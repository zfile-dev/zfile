package im.zhaojun.zfile.module.mcp.tool;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.link.model.request.QueryDownloadLogRequest;
import im.zhaojun.zfile.module.link.model.request.QueryLoginLogRequest;
import im.zhaojun.zfile.module.log.model.entity.DownloadLog;
import im.zhaojun.zfile.module.log.model.entity.LoginLog;
import im.zhaojun.zfile.module.log.service.DownloadLogService;
import im.zhaojun.zfile.module.log.service.LogFileService;
import im.zhaojun.zfile.module.log.service.LoginLogService;
import im.zhaojun.zfile.module.log.service.LogQueryFilters;
import im.zhaojun.zfile.module.mcp.McpInput;
import im.zhaojun.zfile.module.mcp.McpProtocolHandler.InvalidArguments;
import im.zhaojun.zfile.module.mcp.McpLicenseTier;
import im.zhaojun.zfile.module.mcp.extension.McpLogSourceContributor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.List;
import java.util.function.BiFunction;

import static im.zhaojun.zfile.module.mcp.McpInput.optionalInt;
import static im.zhaojun.zfile.module.mcp.McpInput.titled;

/**
 * 开源版日志来源贡献者：登录日志、下载日志和运行日志尾部。
 */
@Component
@RequiredArgsConstructor
class OpenSourceMcpLogSources implements McpLogSourceContributor {

    private static final int MAX_TAIL_BYTES = 64 * 1024;

    private static final List<String> LOGIN_FIELDS = List.of(
            "id", "username", "createTime", "ip", "userAgent", "referer", "result");

    private static final List<String> DOWNLOAD_FIELDS = List.of("id", "downloadType", "path", "storageKey",
            "storageName", "createTime", "ip", "shortKey", "shareKey", "fileCount", "fileList", "userAgent", "referer");

    private static final List<String> QUERY_OPTIONS = List.of("beforeId", "fields", "startTime", "endTime", "shareKey");

    private static final McpInput LOGIN_QUERY = pageInput("login", LOGIN_FIELDS)
            .nonBlankString("username", null)
            .nonBlankString("result", null);

    private static final McpInput DOWNLOAD_QUERY = pageInput("download", DOWNLOAD_FIELDS)
            .nonBlankString("storageKey", "精确")
            .nonBlankString("path", null)
            .nonBlankString("shortKey", null)
            .nonBlankString("shareKey", "精确")
            .choiceArray("downloadType", "匹配任一", List.of(
                    DownloadLog.DOWNLOAD_TYPE_DIRECT_LINK, DownloadLog.DOWNLOAD_TYPE_SHORT_LINK, DownloadLog.DOWNLOAD_TYPE_PROXY,
                    DownloadLog.DOWNLOAD_TYPE_FILE, DownloadLog.DOWNLOAD_TYPE_FILE_BATCH, DownloadLog.DOWNLOAD_TYPE_FILE_PACKAGE,
                    DownloadLog.DOWNLOAD_TYPE_SHARE, DownloadLog.DOWNLOAD_TYPE_SHARE_BATCH, DownloadLog.DOWNLOAD_TYPE_SHARE_PACKAGE,
                    DownloadLog.DOWNLOAD_TYPE_PREVIEW));

    private final LoginLogService loginLogService;

    private final DownloadLogService downloadLogService;

    private final LogFileService logFileService;

    private final McpRequestBinding binding;

    private static McpInput pageInput(String name, List<String> fields) {
        return titled(name)
                .integer("page", "默认 1，与 beforeId 互斥", 1, Integer.MAX_VALUE)
                .integer("limit", "默认 50", 1, 500)
                .integer("beforeId", "传上页 nextBeforeId", 1, Integer.MAX_VALUE)
                .choiceArray("fields", "投影", fields)
                .stringArray("searchDate", "东八区 1–2 个 yyyy-MM-dd")
                .nonBlankString("startTime", "ISO 8601 带时区，含")
                .nonBlankString("endTime", "同 startTime，不含")
                .nonBlankString("ip", null)
                .nonBlankString("userAgent", null)
                .nonBlankString("referer", null);
    }

    @Override
    public List<Source> sources() {
        return List.of(
                new Source("login", "分页查看登录日志", McpLicenseTier.OPEN_SOURCE, LOGIN_QUERY, this::queryLoginLogs),
                new Source("download", "分页查看下载日志", McpLicenseTier.OPEN_SOURCE, DOWNLOAD_QUERY, this::queryDownloadLogs),
                new Source("runtime", "读取运行日志尾部或按偏移续查", McpLicenseTier.OPEN_SOURCE,
                        titled("runtime").nonBlankString("fileKey", "默认 zfile.log")
                                .integer("limit", "默认 200 行", 1, 500)
                                .longInt("offset", "字节偏移，默认读尾部", 0, Long.MAX_VALUE)
                                .nonBlankString("keyword", "匹配脱敏后内容"),
                        this::readRuntime));
    }

    private JsonNode queryLoginLogs(ObjectNode query) {
        var request = binding.validated(filters(query), QueryLoginLogRequest.class, "query");
        return page(query, LOGIN_FIELDS, LogQueryFilters.login(request), LoginLog.class,
                LoginLog::getId, LoginLog::getCreateTime, loginLogService::selectPage);
    }

    private JsonNode queryDownloadLogs(ObjectNode query) {
        var request = binding.validated(filters(query), QueryDownloadLogRequest.class, "query");
        var conditions = LogQueryFilters.download(request);
        if (query.has("shareKey")) {
            conditions.eq(DownloadLog::getShareKey, query.get("shareKey").stringValue());
        }
        return page(query, DOWNLOAD_FIELDS, conditions, DownloadLog.class,
                DownloadLog::getId, DownloadLog::getCreateTime, downloadLogService::selectPage);
    }

    private ObjectNode filters(ObjectNode query) {
        if (query.has("page") && query.has("beforeId")) {
            throw new InvalidArguments("query.page 和 query.beforeId 不能同时使用");
        }
        if (query.has("searchDate") && (query.get("searchDate").isEmpty() || query.has("startTime") || query.has("endTime"))) {
            throw new InvalidArguments("query.searchDate 必须包含一至两个日期且不能同时指定精确时间");
        }
        return query.deepCopy().without(QUERY_OPTIONS);
    }

    private <T> JsonNode page(ObjectNode query, List<String> available, LambdaQueryWrapper<T> conditions, Class<T> type,
                              SFunction<T, Integer> id, SFunction<T, Date> time, BiFunction<Page<T>, Wrapper<T>, Page<T>> select) {
        var fields = query.has("fields") ? query.get("fields").valueStream().map(JsonNode::stringValue).toList() : available;
        if (query.has("beforeId")) {
            conditions.lt(id, query.get("beforeId").intValue());
        }
        McpToolFactory.timeRange(query).applyTo(conditions, time);
        // 主键始终用于续查。只查询客户端要求的列，避免加载登录密码和不需要的批量文件清单。
        conditions.select(type, field -> fields.contains(field.getProperty())).orderByDesc(id);
        var page = select.apply(new Page<>(optionalInt(query, "page", 1), optionalInt(query, "limit", 50)), conditions);
        var response = McpToolFactory.pageResult(page);
        if (query.has("beforeId")) {
            response.remove("nextPage");
        }
        if (response.get("hasMore").booleanValue() && !page.getRecords().isEmpty()) {
            response.put("nextBeforeId", id.apply(page.getRecords().getLast()));
        }
        for (JsonNode item : response.get("items")) {
            ObjectNode row = (ObjectNode) item;
            row.properties().removeIf(entry -> !fields.contains(entry.getKey()));
            if (row.path("referer").isString()) {
                row.put("referer", LogSanitizer.sanitizeUrlQuery(row.get("referer").stringValue()));
            }
        }
        return response;
    }

    private JsonNode readRuntime(ObjectNode query) {
        String fileKey = query.path("fileKey").stringValue("zfile.log");
        int limit = optionalInt(query, "limit", 200);
        String keyword = query.path("keyword").stringValue("");
        boolean tail = !query.has("offset");
        try (var file = new RandomAccessFile(logFileService.resolve(fileKey).toFile(), "r")) {
            long length = file.length();
            long offset = tail ? Math.max(0, length - MAX_TAIL_BYTES) : query.get("offset").longValue();
            if (offset > length) {
                offset = 0;
            }
            // 客户端可自选偏移，截断令牌的字段名会破坏脱敏。跳过读区两端的不完整行。
            boolean skip = false;
            if (offset > 0) {
                file.seek(offset - 1);
                skip = file.read() != '\n';
            }
            byte[] bytes = new byte[(int) Math.min(length - offset, MAX_TAIL_BYTES)];
            file.readFully(bytes);
            var lines = new ArrayDeque<String>();
            int used = 0;
            int start = 0;
            boolean truncated = skip || tail && offset > 0;
            boolean more = offset + bytes.length < length;
            for (int end = 0; end <= bytes.length; end++) {
                if (end < bytes.length && bytes[end] != '\n') {
                    continue;
                }
                // 仅首次看尾部时展示尚未换行的末行，续读偏移始终停在完整行之后。
                if (end == bytes.length && (!tail || end == start || more)) {
                    break;
                }
                if (!skip) {
                    String line = LogSanitizer.sanitizeUrlQuery(new String(bytes, start, end - start, StandardCharsets.UTF_8).stripTrailing());
                    if (line.contains(keyword)) {
                        int size = line.getBytes(StandardCharsets.UTF_8).length + 1;
                        if (!tail && !lines.isEmpty() && (lines.size() == limit || used + size > MAX_TAIL_BYTES)) {
                            more = true;
                            break;
                        }
                        lines.addLast(line);
                        used += size;
                        while (lines.size() > limit || used > MAX_TAIL_BYTES) {
                            used -= lines.removeFirst().getBytes(StandardCharsets.UTF_8).length + 1;
                            truncated = true;
                        }
                    }
                }
                skip = false;
                if (end < bytes.length) {
                    start = end + 1;
                }
            }
            if (start == 0 && bytes.length == MAX_TAIL_BYTES) {
                start = bytes.length;
                truncated = true;
            }
            long next = offset + start;
            return JsonUtil.createObject().put("fileKey", fileKey).put("content", String.join("\n", lines))
                    .put("nextOffset", next).put("hasMore", more).put("truncated", truncated);
        } catch (IOException e) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "读取运行日志失败", e);
        }
    }

}