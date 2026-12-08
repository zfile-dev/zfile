package im.zhaojun.zfile.core.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link RuleEffectiveTimeUtils} 工具类测试。
 *
 * @author zhaojun
 */
@DisplayName("RuleEffectiveTimeUtils 工具类测试")
class RuleEffectiveTimeUtilsTest {

    /** 固定基准时间点，避免依赖系统时钟。 */
    private static final long T = 1_700_000_000_000L;

    private static final Date NOW = new Date(T);

    private static final Date BEFORE = new Date(T - 1000L);

    private static final Date AFTER = new Date(T + 1000L);

    @Nested
    @DisplayName("isWithinEffectiveRange 区间判断")
    class IsWithinEffectiveRangeTest {

        @Test
        @DisplayName("起止均为空表示永久有效")
        void bothNull_returnsTrue() {
            assertTrue(RuleEffectiveTimeUtils.isWithinEffectiveRange(null, null, NOW));
        }

        @Test
        @DisplayName("仅设起始-当前早于起始未生效")
        void onlyStart_nowBeforeStart_returnsFalse() {
            assertFalse(RuleEffectiveTimeUtils.isWithinEffectiveRange(NOW, null, BEFORE));
        }

        @Test
        @DisplayName("仅设起始-当前等于起始生效")
        void onlyStart_nowEqualsStart_returnsTrue() {
            assertTrue(RuleEffectiveTimeUtils.isWithinEffectiveRange(NOW, null, new Date(T)));
        }

        @Test
        @DisplayName("仅设起始-当前晚于起始生效")
        void onlyStart_nowAfterStart_returnsTrue() {
            assertTrue(RuleEffectiveTimeUtils.isWithinEffectiveRange(NOW, null, AFTER));
        }

        @Test
        @DisplayName("仅设结束-当前早于结束生效")
        void onlyEnd_nowBeforeEnd_returnsTrue() {
            assertTrue(RuleEffectiveTimeUtils.isWithinEffectiveRange(null, NOW, BEFORE));
        }

        @Test
        @DisplayName("仅设结束-当前等于结束生效")
        void onlyEnd_nowEqualsEnd_returnsTrue() {
            assertTrue(RuleEffectiveTimeUtils.isWithinEffectiveRange(null, NOW, new Date(T)));
        }

        @Test
        @DisplayName("仅设结束-当前晚于结束已过期")
        void onlyEnd_nowAfterEnd_returnsFalse() {
            assertFalse(RuleEffectiveTimeUtils.isWithinEffectiveRange(null, NOW, AFTER));
        }

        @Test
        @DisplayName("闭区间内生效")
        void range_within_returnsTrue() {
            assertTrue(RuleEffectiveTimeUtils.isWithinEffectiveRange(BEFORE, AFTER, NOW));
        }

        @Test
        @DisplayName("早于区间起点未生效")
        void range_beforeStart_returnsFalse() {
            assertFalse(RuleEffectiveTimeUtils.isWithinEffectiveRange(NOW, AFTER, BEFORE));
        }

        @Test
        @DisplayName("晚于区间终点已过期")
        void range_afterEnd_returnsFalse() {
            assertFalse(RuleEffectiveTimeUtils.isWithinEffectiveRange(BEFORE, NOW, AFTER));
        }

        @Test
        @DisplayName("区间端点为闭区间-等于起点生效")
        void range_atStart_returnsTrue() {
            assertTrue(RuleEffectiveTimeUtils.isWithinEffectiveRange(NOW, AFTER, new Date(T)));
        }

        @Test
        @DisplayName("区间端点为闭区间-等于终点生效")
        void range_atEnd_returnsTrue() {
            assertTrue(RuleEffectiveTimeUtils.isWithinEffectiveRange(BEFORE, NOW, new Date(T)));
        }

        @Test
        @DisplayName("起点晚于终点的非法区间恒不生效")
        void invalidRange_startAfterEnd_returnsFalse() {
            assertFalse(RuleEffectiveTimeUtils.isWithinEffectiveRange(AFTER, BEFORE, NOW));
        }

    }

}