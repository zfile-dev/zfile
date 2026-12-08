package im.zhaojun.zfile.module.monitor.model.enums;

import lombok.Getter;

import java.time.Duration;

/**
 * 监控趋势查询时间范围。
 *
 * @author zhaojun
 */
@Getter
public enum MonitorTrendRange {

    /**
     * 近 10 分钟的全部采样点，每 5 秒一个；等价于 /info 的 trend。
     */
    RECENT("recent", null, true),

    /**
     * 聚合历史近 1 小时。
     */
    HOUR_1("1h", Duration.ofHours(1), false),

    /**
     * 聚合历史近 6 小时。
     */
    HOUR_6("6h", Duration.ofHours(6), false),

    /**
     * 聚合历史近 24 小时。
     */
    HOUR_24("24h", Duration.ofHours(24), false),

    /**
     * 聚合历史全部数据。
     */
    ALL("all", null, false);

    /**
     * 前后端约定的范围标识（请求参数值）。
     */
    private final String value;

    /**
     * 裁剪窗口时长；{@code null} 表示不裁剪（取对应 buffer 全量）。
     */
    private final Duration window;

    /**
     * 是否查询高频缓冲（recentBuffer）；为 {@code false} 时查询聚合历史（historyBuffer）。
     */
    private final boolean recent;

    MonitorTrendRange(String value, Duration window, boolean recent) {
        this.value = value;
        this.window = window;
        this.recent = recent;
    }

    /**
     * 按请求参数值解析范围枚举。
     *
     * @param   value
     *          请求参数值（大小写不敏感）
     * @return  匹配的枚举，无匹配返回 {@code null}
     */
    public static MonitorTrendRange fromValue(String value) {
        if (value == null) {
            return null;
        }
        for (MonitorTrendRange range : values()) {
            if (range.value.equalsIgnoreCase(value)) {
                return range;
            }
        }
        return null;
    }

}