package im.zhaojun.zfile.module.mcp.tool;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.log.model.entity.DownloadLog;
import im.zhaojun.zfile.module.log.model.entity.LoginLog;
import im.zhaojun.zfile.module.log.service.DownloadLogService;
import im.zhaojun.zfile.module.log.service.LogFileService;
import im.zhaojun.zfile.module.log.service.LoginLogService;
import im.zhaojun.zfile.module.mcp.McpInput;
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
import java.util.List;

import static im.zhaojun.zfile.module.mcp.McpInput.optionalInt;
import static im.zhaojun.zfile.module.mcp.McpInput.titled;

/**
 * 开源版日志来源贡献者：登录日志、下载日志和运行日志尾部。
 */
@Component
@RequiredArgsConstructor
class OpenSourceMcpLogSources implements McpLogSourceContributor {

    private static final int MAX_TAIL_BYTES = 64 * 1024;

    private static final McpInput LOGIN_QUERY = titled("login")
            .integer("page", "页码，从 1 开始，默认 1", 1, Integer.MAX_VALUE)
            .integer("limit", "每页条数，默认 50，上限 500", 1, 500);

    private static final McpInput DOWNLOAD_QUERY = titled("download")
            .integer("page", "页码，从 1 开始，默认 1", 1, Integer.MAX_VALUE)
            .integer("limit", "每页条数，默认 50，上限 500", 1, 500);

    private final LoginLogService loginLogService;

    private final DownloadLogService downloadLogService;

    private final LogFileService logFileService;

    @Override
    public List<Source> sources() {
        return List.of(
                new Source("login", "分页查看登录日志", McpLicenseTier.OPEN_SOURCE, LOGIN_QUERY, this::queryLoginLogs),
                new Source("download", "分页查看下载日志", McpLicenseTier.OPEN_SOURCE, DOWNLOAD_QUERY, this::queryDownloadLogs),
                new Source("runtime", "读取运行日志 zfile.log 尾部（使用顶层 lines 参数）", McpLicenseTier.OPEN_SOURCE, null, this::readRuntimeTail));
    }

    private JsonNode queryLoginLogs(ObjectNode query) {
        Page<LoginLog> page = loginLogService.selectPage(
                toPage(query), Wrappers.<LoginLog>lambdaQuery().orderByDesc(LoginLog::getId));
        return McpToolFactory.pageResult(page);
    }

    private JsonNode queryDownloadLogs(ObjectNode query) {
        Page<DownloadLog> page = downloadLogService.selectPage(
                toPage(query), Wrappers.<DownloadLog>lambdaQuery().orderByDesc(DownloadLog::getId));
        return McpToolFactory.pageResult(page);
    }

    private <T> Page<T> toPage(ObjectNode query) {
        int pageNum = optionalInt(query, "page", 1);
        int limit = optionalInt(query, "limit", 50);
        return new Page<>(pageNum, limit);
    }

    private JsonNode readRuntimeTail(ObjectNode arguments) {
        int maxLines = optionalInt(arguments, "lines", 200);
        try (var file = new RandomAccessFile(logFileService.resolve("zfile.log").toFile(), "r")) {
            long length = file.length();
            long offset = Math.max(0, length - MAX_TAIL_BYTES);
            boolean skipFirstLine = false;
            if (offset > 0) {
                file.seek(offset - 1);
                int previous = file.read();
                skipFirstLine = previous != '\n' && previous != '\r';
            }
            byte[] bytes = new byte[(int) (length - offset)];
            file.readFully(bytes);
            List<String> lines = new String(bytes, StandardCharsets.UTF_8).lines().skip(skipFirstLine ? 1 : 0).toList();
            // 短密钥替换为掩码后可能变长，输出按脱敏后的 UTF-8 字节数重新计量。
            ArrayDeque<String> tail = new ArrayDeque<>();
            int usedBytes = 0;
            for (int i = lines.size() - 1; i >= 0 && tail.size() < maxLines; i--) {
                String sanitized = LogSanitizer.sanitize(lines.get(i));
                int lineBytes = sanitized.getBytes(StandardCharsets.UTF_8).length + (tail.isEmpty() ? 0 : 1);
                if (usedBytes + lineBytes > MAX_TAIL_BYTES) {
                    break;
                }
                tail.addFirst(sanitized);
                usedBytes += lineBytes;
            }
            return JsonUtil.toJsonNode(String.join("\n", tail));
        } catch (IOException e) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "读取运行日志失败", e);
        }
    }

}