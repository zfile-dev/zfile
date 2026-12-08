package im.zhaojun.zfile.core.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.format.DateTimeParseException;
import java.util.Calendar;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.*;

/**
 * DateUtils 工具类测试
 *
 * @author zhaojun
 */
@DisplayName("DateUtils 工具类测试")
class DateUtilsTest {

    @Nested
    @DisplayName("format 方法测试")
    class FormatTest {

        @Test
        @DisplayName("格式化日期 - 空值处理")
        void format_nullDate() {
            assertNull(DateUtils.format(null, "yyyy-MM-dd"));
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
                "yyyy/MM/dd|2023/12/23",
                "yyyy-MM-dd HH:mm:ss|2023-12-23 12:30:45"
        })
        @DisplayName("格式化日期 - 按指定格式输出")
        void format_pattern(String pattern, String expected) {
            // 使用Calendar构建确定的日期，避免时区问题
            Calendar cal = Calendar.getInstance();
            cal.set(2023, Calendar.DECEMBER, 23, 12, 30, 45);
            cal.set(Calendar.MILLISECOND, 0);
            Date date = cal.getTime();

            assertEquals(expected, DateUtils.format(date, pattern));
        }

    }

    @Nested
    @DisplayName("formatDateTime 方法测试")
    class FormatDateTimeTest {

        @Test
        @DisplayName("格式化为标准日期时间格式")
        void formatDateTime_normalCase() {
            Calendar cal = Calendar.getInstance();
            cal.set(2023, Calendar.DECEMBER, 23, 14, 30, 0);
            cal.set(Calendar.MILLISECOND, 0);
            Date date = cal.getTime();

            String result = DateUtils.formatDateTime(date);
            assertEquals("2023-12-23 14:30:00", result);
        }

        @Test
        @DisplayName("格式化为标准日期时间格式 - 空值处理")
        void formatDateTime_nullDate() {
            assertNull(DateUtils.formatDateTime(null));
        }

    }

    @Nested
    @DisplayName("parseDate 方法测试")
    class ParseDateTest {

        @Test
        @DisplayName("解析日期字符串 - 正常格式")
        void parseDate_normalCase() {
            Date date = DateUtils.parseDate("2023-12-23");
            assertNotNull(date);

            Calendar cal = Calendar.getInstance();
            cal.setTime(date);
            assertEquals(2023, cal.get(Calendar.YEAR));
            assertEquals(Calendar.DECEMBER, cal.get(Calendar.MONTH));
            assertEquals(23, cal.get(Calendar.DAY_OF_MONTH));
        }

        @ParameterizedTest
        @ValueSource(strings = {"invalid-date", "23/12/2023"})
        @DisplayName("解析日期字符串 - 无效或格式不符")
        void parseDate_invalidInput(String input) {
            assertThrows(DateTimeParseException.class, () -> DateUtils.parseDate(input));
        }

    }

    @Nested
    @DisplayName("beginOfDay 方法测试")
    class BeginOfDayTest {

        @Test
        @DisplayName("获取当天开始时间")
        void beginOfDay_normalCase() {
            Calendar cal = Calendar.getInstance();
            cal.set(2023, Calendar.DECEMBER, 23, 14, 30, 45);
            Date date = cal.getTime();

            Date result = DateUtils.beginOfDay(date);

            Calendar resultCal = Calendar.getInstance();
            resultCal.setTime(result);
            assertEquals(0, resultCal.get(Calendar.HOUR_OF_DAY));
            assertEquals(0, resultCal.get(Calendar.MINUTE));
            assertEquals(0, resultCal.get(Calendar.SECOND));
            assertEquals(0, resultCal.get(Calendar.MILLISECOND));
            assertEquals(23, resultCal.get(Calendar.DAY_OF_MONTH));
        }

        @Test
        @DisplayName("获取当天开始时间 - 空值处理")
        void beginOfDay_nullDate() {
            assertNull(DateUtils.beginOfDay(null));
        }

    }

    @Nested
    @DisplayName("endOfDay 方法测试")
    class EndOfDayTest {

        @Test
        @DisplayName("获取当天结束时间")
        void endOfDay_normalCase() {
            Calendar cal = Calendar.getInstance();
            cal.set(2023, Calendar.DECEMBER, 23, 10, 0, 0);
            Date date = cal.getTime();

            Date result = DateUtils.endOfDay(date);

            Calendar resultCal = Calendar.getInstance();
            resultCal.setTime(result);
            assertEquals(23, resultCal.get(Calendar.HOUR_OF_DAY));
            assertEquals(59, resultCal.get(Calendar.MINUTE));
            assertEquals(59, resultCal.get(Calendar.SECOND));
            assertEquals(23, resultCal.get(Calendar.DAY_OF_MONTH));
        }

        @Test
        @DisplayName("获取当天结束时间 - 空值处理")
        void endOfDay_nullDate() {
            assertNull(DateUtils.endOfDay(null));
        }

    }

    @Nested
    @DisplayName("isExpired 方法测试")
    class IsExpiredTest {

        @ParameterizedTest(name = "[{index}] 当前时间 {0} 毫秒后失效 -> 过期 {1}")
        @CsvSource({
                "-60000, true",
                "60000, false"
        })
        @DisplayName("当前时间晚于失效时间时已过期")
        void isExpired_comparesWithCurrentTime(long offsetMillis, boolean expected) {
            assertEquals(expected, DateUtils.isExpired(new Date(System.currentTimeMillis() + offsetMillis)));
        }

        @Test
        @DisplayName("失效时间为 null 时视为永久有效")
        void isExpired_nullDate() {
            assertFalse(DateUtils.isExpired(null));
        }

    }

    @Nested
    @DisplayName("formatDuration 方法测试")
    class FormatDurationTest {

        @Test
        @DisplayName("格式化 - null 值")
        void formatDuration_null() {
            assertEquals("0秒", DateUtils.formatDuration(null));
        }

        @ParameterizedTest
        @CsvSource({
                "0, 0秒",
                "-1000, 0秒",
                "30000, 30秒",
                "300000, 5分钟",
                "7200000, 2小时",
                "259200000, 3天",
                "5400000, 1小时30分钟",
                "330000, 5分钟30秒",
                "93784000, 1天2小时3分钟4秒"
        })
        @DisplayName("格式化 - 单位组合")
        void formatDuration_units(long millis, String expected) {
            assertEquals(expected, DateUtils.formatDuration(millis));
        }

    }

}