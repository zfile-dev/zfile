package im.zhaojun.zfile.module.log.service;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import lombok.RequiredArgsConstructor;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
public class LogLevelService {

    private static final List<String> LEVELS = List.of("TRACE", "DEBUG", "INFO", "WARN", "ERROR", "OFF");

    private final AuditLogService audit;

    private final Map<Logger, Temporary> changes = new HashMap<>();

    private record Temporary(Level original, Level applied, long expiresAt) {
    }

    private static LoggerContext context() {
        return (LoggerContext) LoggerFactory.getILoggerFactory();
    }

    public synchronized Map<String, Object> list() {
        restoreExpired(System.currentTimeMillis());
        var loggers = context().getLoggerList().stream().filter(l -> l.getLevel() != null).map(this::describe).toList();
        return Map.of("levels", LEVELS, "loggers", loggers);
    }

    private Map<String, Object> describe(Logger logger) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("name", logger.getName());
        result.put("level", logger.getLevel() == null ? null : logger.getLevel().toString());
        var change = changes.get(logger);
        if (change != null) {
            result.put("expiresAt", change.expiresAt());
            result.put("restoreLevel", change.original() == null ? null : change.original().toString());
        }
        return result;
    }

    public Map<String, Object> temporary(String name, String value, int durationMinutes) {
        var logger = context().exists(name);
        if (logger == null || logger.getLevel() == null) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "请指定已配置级别的日志记录器");
        }
        return update(name, value, durationMinutes);
    }

    public Map<String, Object> update(String name, String value, Integer durationMinutes) {
        if (name == null || name.isBlank() || name.length() > 256 || name.chars().anyMatch(Character::isISOControl)) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "无效的日志记录器名称");
        }
        if (durationMinutes != null && (durationMinutes < 1 || durationMinutes > 60)) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "临时日志级别有效期须为 1 到 60 分钟");
        }
        Level level = value == null || value.isBlank() ? null : Level.toLevel(value, null);
        if (level == null && (value != null && !value.isBlank() || durationMinutes != null || "ROOT".equalsIgnoreCase(name))) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "不支持的日志级别");
        }
        var result = apply(name, level, durationMinutes);
        audit.success(AuditLogActionEnum.LOG_LEVEL_UPDATE, "LOGGER", name, name,
                "日志级别已更新为 " + (level == null ? "继承" : level), result);
        return result;
    }

    private synchronized Map<String, Object> apply(String name, Level level, Integer durationMinutes) {
        long now = System.currentTimeMillis();
        restoreExpired(now);
        var logger = context().getLogger(name);
        var previous = changes.remove(logger);
        if (durationMinutes != null) {
            // 连续调整只延后到期时间，保留第一次临时调整前的值。
            var original = previous == null ? logger.getLevel() : previous.original();
            changes.put(logger, new Temporary(original, level, now + TimeUnit.MINUTES.toMillis(durationMinutes)));
        }
        logger.setLevel(level);
        return describe(logger);
    }

    @Scheduled(fixedDelay = 1000)
    void restore() {
        restoreExpired(System.currentTimeMillis());
    }

    synchronized void restoreExpired(long now) {
        changes.entrySet().removeIf(entry -> {
            var logger = entry.getKey();
            var change = entry.getValue();
            if (logger.getLevel() != change.applied()) {
                return true;
            }
            if (now < change.expiresAt()) {
                return false;
            }
            logger.setLevel(change.original());
            return true;
        });
    }

}