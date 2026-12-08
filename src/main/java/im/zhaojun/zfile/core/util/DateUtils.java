package im.zhaojun.zfile.core.util;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;

/**
 * 日期格式化、偏移与区间处理工具类。
 *
 * @author zhaojun
 */
public class DateUtils {

    public static final String NORM_DATETIME_PATTERN = "yyyy-MM-dd HH:mm:ss";

    public static final String NORM_DATE_PATTERN = "yyyy-MM-dd";

    private static final DateTimeFormatter NORM_DATETIME_FORMATTER = DateTimeFormatter.ofPattern(NORM_DATETIME_PATTERN);

    private static final DateTimeFormatter NORM_DATE_FORMATTER = DateTimeFormatter.ofPattern(NORM_DATE_PATTERN);

    /**
     * 格式化日期
     *
     * @param   date
     *          日期
     *
     * @param   pattern
     *          格式
     *
     * @return  格式化后的字符串
     */
    public static String format(Date date, String pattern) {
        if (date == null) {
            return null;
        }
        LocalDateTime localDateTime = date.toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime();
        return localDateTime.format(getFormatter(pattern));
    }

    private static DateTimeFormatter getFormatter(String pattern) {
        if (NORM_DATETIME_PATTERN.equals(pattern)) {
            return NORM_DATETIME_FORMATTER;
        }
        if (NORM_DATE_PATTERN.equals(pattern)) {
            return NORM_DATE_FORMATTER;
        }
        return DateTimeFormatter.ofPattern(pattern);
    }

    /**
     * 格式化日期时间为 yyyy-MM-dd HH:mm:ss 格式
     *
     * @param   date
     *          日期
     *
     * @return  格式化后的字符串
     */
    public static String formatDateTime(Date date) {
        return format(date, NORM_DATETIME_PATTERN);
    }

    /**
     * 解析日期字符串（yyyy-MM-dd 格式）
     *
     * @param   dateStr
     *          日期字符串
     *
     * @return  日期对象
     */
    public static Date parseDate(String dateStr) {
        LocalDate localDate = LocalDate.parse(dateStr, NORM_DATE_FORMATTER);
        return Date.from(localDate.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    /**
     * 获取指定日期的开始时间（00:00:00）
     *
     * @param   date
     *          日期
     *
     * @return  当天开始时间
     */
    public static Date beginOfDay(Date date) {
        if (date == null) {
            return null;
        }
        LocalDate localDate = date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
        return Date.from(localDate.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    /**
     * 获取指定日期的结束时间（23:59:59.999）
     *
     * @param   date
     *          日期
     *
     * @return  当天结束时间
     */
    public static Date endOfDay(Date date) {
        if (date == null) {
            return null;
        }
        LocalDate localDate = date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
        LocalDateTime endOfDay = localDate.atTime(23, 59, 59, 999_999_999);
        return Date.from(endOfDay.atZone(ZoneId.systemDefault()).toInstant());
    }

    /**
     * 获取日期区间首个日期当天的开始时间，用于把前端日期选择器的 [起, 止] 区间转换为查询下界。
     *
     * @param   dateRange
     *          日期区间
     *
     * @return  首个日期当天开始时间，区间为 null 或空时返回 null
     */
    public static Date beginOfFirstDay(List<Date> dateRange) {
        if (dateRange == null || dateRange.isEmpty()) {
            return null;
        }
        return beginOfDay(dateRange.getFirst());
    }

    /**
     * 获取日期区间最后一个日期当天的结束时间，用于把前端日期选择器的 [起, 止] 区间转换为查询上界。
     *
     * @param   dateRange
     *          日期区间
     *
     * @return  最后一个日期当天结束时间，区间为 null 或空时返回 null
     */
    public static Date endOfLastDay(List<Date> dateRange) {
        if (dateRange == null || dateRange.isEmpty()) {
            return null;
        }
        return endOfDay(dateRange.getLast());
    }

    /**
     * 判断失效时间是否已过，当前时间晚于失效时间才算过期。
     * null 视为永久有效（分享链接以 null 表示永久）；短链以 9999-12-31 表示永久，按普通日期比较同样不会过期。
     *
     * @param   expireDate
     *          失效时间，可为 null
     *
     * @return  是否已过期
     */
    public static boolean isExpired(Date expireDate) {
        return expireDate != null && new Date().after(expireDate);
    }

    /**
     * 将毫秒时长格式化为易读的中文时间格式
     *
     * @param   millis
     *          毫秒数
     *
     * @return  格式化后的时间字符串，如 "1天2小时3分钟4秒"
     */
    public static String formatDuration(Long millis) {
        if (millis == null || millis <= 0) {
            return "0秒";
        }
        Duration d = Duration.ofMillis(millis);
        long days = d.toDays();
        long hours = d.toHoursPart();
        long minutes = d.toMinutesPart();
        long seconds = d.toSecondsPart();

        StringBuilder sb = new StringBuilder();
        if (days > 0) sb.append(days).append("天");
        if (hours > 0) sb.append(hours).append("小时");
        if (minutes > 0) sb.append(minutes).append("分钟");
        if (seconds > 0 || sb.isEmpty()) sb.append(seconds).append("秒");
        return sb.toString();
    }

}