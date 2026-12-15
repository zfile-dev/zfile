package im.zhaojun.zfile.core.model.request;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Date;
import java.util.List;

/**
 * 列表、导出和按条件删除按同一业务时区解释日历日期，避免受 JVM 默认时区影响。
 */
public record QueryDateRange(Instant from, Instant to, boolean inclusiveEnd) {

    private static final ZoneOffset ZONE = ZoneOffset.ofHours(8);

    private static final DateTimeFormatter LEGACY_FORMAT = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
            .withResolverStyle(ResolverStyle.STRICT);

    public QueryDateRange {
        if (from != null && to != null && (from.isAfter(to) || (!inclusiveEnd && from.equals(to)))) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "开始日期不能晚于结束日期");
        }
    }

    /** searchDate 始终按整天查询，兼容旧版带时分秒的值和仅选一天的请求。 */
    public static QueryDateRange days(List<String> dates) {
        if (dates == null || dates.isEmpty()) {
            return new QueryDateRange(null, null, false);
        }
        if (dates.size() > 2) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "日期范围最多包含两个日期");
        }
        LocalDate start = parse(dates.getFirst()).toLocalDate();
        LocalDate end = dates.size() == 1 ? start : parse(dates.getLast()).toLocalDate();
        return new QueryDateRange(start.atStartOfDay().toInstant(ZONE),
                end.plusDays(1).atStartOfDay().toInstant(ZONE), false);
    }

    /** 链接查询允许单侧边界。仅旧版显式传入的结束时刻保留精确的闭区间语义。 */
    public static QueryDateRange creation(String start, String end) {
        Instant from = start == null ? null : parse(start).toInstant(ZONE);
        if (end == null) {
            return new QueryDateRange(from, null, false);
        }
        LocalDateTime until = parse(end);
        boolean precise = end.length() > 10;
        return new QueryDateRange(from, (precise ? until : until.plusDays(1)).toInstant(ZONE), precise);
    }

    private static LocalDateTime parse(String value) {
        if (value == null || value.isBlank()) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "日期不能为空");
        }
        try {
            return value.length() == 10 ? LocalDate.parse(value).atStartOfDay() : LocalDateTime.parse(value, LEGACY_FORMAT);
        } catch (DateTimeException e) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "日期格式应为 yyyy-MM-dd 或 yyyy-MM-dd HH:mm:ss", e);
        }
    }

    public <T> void applyTo(LambdaQueryWrapper<T> query, SFunction<T, Date> column) {
        if (from != null) {
            query.ge(column, Date.from(from));
        }
        if (to != null) {
            if (inclusiveEnd) {
                query.le(column, Date.from(to));
            } else {
                query.lt(column, Date.from(to));
            }
        }
    }

}