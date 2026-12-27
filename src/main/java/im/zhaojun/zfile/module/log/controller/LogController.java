package im.zhaojun.zfile.module.log.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import im.zhaojun.zfile.core.util.DateUtils;
import cn.hutool.core.util.ZipUtil;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.FileResponseUtil;
import im.zhaojun.zfile.module.log.model.LogContentResult;
import im.zhaojun.zfile.module.log.model.LogFileDescriptor;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.service.LogFileService;
import im.zhaojun.zfile.module.log.service.LogTailReader;
import im.zhaojun.zfile.module.log.service.LogLevelService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

/**
 * 获取系统日志接口
 *
 * @author zhaojun
 */
@Tag(name = "日志")
@ApiSort(8)
@Slf4j
@RestController
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin")
public class LogController {

    @Value("${zfile.log.path}")
    private String zfileLogPath;

    private final LogFileService logFileService;

    private final LogTailReader logTailReader;

    private final AuditLogService auditLogService;

    private final LogLevelService levels;

    public LogController(LogFileService logFileService, LogTailReader logTailReader,
                         AuditLogService auditLogService, LogLevelService levels) {
        this.levels = levels;
        this.logFileService = logFileService;
        this.logTailReader = logTailReader;
        this.auditLogService = auditLogService;
    }

    @GetMapping("/log/download")
    @Operation(summary = "下载系统日志")
    @DemoDisable
    public ResponseEntity<Resource> downloadLog() {
        if (log.isDebugEnabled()) {
            log.debug("下载诊断日志");
        }

        File fileZip = ZipUtil.zip(zfileLogPath);
        String currentDate = DateUtils.format(new Date(), "yyyy-MM-dd HH:mm:ss");
        auditLogService.success(AuditLogActionEnum.DIAGNOSTIC_LOG_DOWNLOAD, "LOG", null,
                "系统诊断日志", "下载系统诊断日志");
        return FileResponseUtil.exportSingleThread(fileZip, "ZFile 诊断日志 - " + currentDate + ".zip");
    }

    @GetMapping("/log/file/download")
    @Operation(summary = "下载指定日志文件")
    @DemoDisable
    public ResponseEntity<Resource> downloadLogFile(@RequestParam String fileKey) {
        if (log.isDebugEnabled()) {
            log.debug("下载日志文件: {}", fileKey);
        }

        try {
            Path path = logFileService.resolve(fileKey);
            auditLogService.success(AuditLogActionEnum.DIAGNOSTIC_LOG_DOWNLOAD, "LOG", fileKey,
                    path.getFileName().toString(), "下载指定日志文件");
            return FileResponseUtil.exportSingleThread(path.toFile(), path.getFileName().toString());
        } catch (RuntimeException e) {
            auditLogService.fail(AuditLogActionEnum.DIAGNOSTIC_LOG_DOWNLOAD, "LOG", fileKey,
                    null, "下载指定日志文件失败");
            throw e;
        }
    }

    @GetMapping("/log/levels")
    @Operation(summary = "获取所有日志级别配置")
    public AjaxJson<Map<String, Object>> getLogLevels() {
        return AjaxJson.getSuccessData(levels.list());
    }

    public record LogLevelRequest(String level, Integer durationMinutes) {
    }

    @PostMapping("/log/level/{loggerName}")
    @Operation(summary = "设置指定 Logger 的日志级别")
    @DemoDisable
    public AjaxJson<Void> setLogLevel(@PathVariable String loggerName, @RequestBody LogLevelRequest body) {
        levels.update(loggerName, body.level(), body.durationMinutes());
        return AjaxJson.getSuccess();
    }

    @GetMapping("/log/files")
    @Operation(summary = "获取日志文件列表")
    @DemoDisable
    public AjaxJson<List<LogFileDescriptor>> getLogFiles() {
        return AjaxJson.getSuccessData(logFileService.listFiles());
    }

    @GetMapping("/log/content/tail")
    @Operation(summary = "获取日志文件末尾内容")
    @DemoDisable
    public AjaxJson<LogContentResult> tailLogContent(
            @RequestParam String fileKey,
            @RequestParam(defaultValue = "200") int lines) throws IOException {
        Path path = logFileService.resolve(fileKey);
        LogContentResult result = logTailReader.tailLines(path, lines);
        return AjaxJson.getSuccessData(result);
    }

    @GetMapping("/log/content")
    @Operation(summary = "按偏移量获取日志内容")
    @DemoDisable
    public AjaxJson<LogContentResult> getLogContent(
            @RequestParam String fileKey,
            @RequestParam(defaultValue = "0") long offset,
            @RequestParam(defaultValue = "200") int limit) throws IOException {
        Path path = logFileService.resolve(fileKey);
        LogContentResult result = logTailReader.readFromOffset(path, offset, limit);
        return AjaxJson.getSuccessData(result);
    }

}