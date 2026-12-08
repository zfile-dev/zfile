package im.zhaojun.zfile.module.dashboard.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import im.zhaojun.zfile.module.dashboard.mapper.DashboardTrendMapper;
import im.zhaojun.zfile.module.dashboard.model.result.DashboardKpiDetailResult;
import im.zhaojun.zfile.module.dashboard.model.result.DashboardTrendItem;
import im.zhaojun.zfile.module.link.mapper.ShortLinkMapper;
import im.zhaojun.zfile.module.link.model.entity.ShortLink;
import im.zhaojun.zfile.module.share.mapper.ShareLinkMapper;
import im.zhaojun.zfile.module.share.model.entity.ShareLink;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceMapper;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.model.entity.User;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * {@link DashboardService} 仪表盘门面服务单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DashboardService 仪表盘门面服务单元测试")
class DashboardServiceTest {

    @Mock
    private StorageSourceMapper storageSourceMapper;

    @Mock
    private UserMapper userMapper;

    @Mock
    private ShareLinkMapper shareLinkMapper;

    @Mock
    private ShortLinkMapper shortLinkMapper;

    @Mock
    private DashboardTrendMapper dashboardTrendMapper;

    @InjectMocks
    private DashboardService dashboardService;

    /**
     * 计数查询构造 LambdaQueryWrapper 时要解析实体列，纯 Mockito 单测未加载 MyBatis，
     * 需提前初始化相关实体的 TableInfo 与 Lambda 列缓存。计数条件由 {@link DashboardServiceIntegrationTest} 覆盖。
     */
    @BeforeAll
    static void initTableInfo() {
        ensureTableInfo(StorageSource.class);
        ensureTableInfo(User.class);
        ensureTableInfo(ShareLink.class);
        ensureTableInfo(ShortLink.class);
    }

    private static synchronized void ensureTableInfo(Class<?> entityClass) {
        TableInfo existing = TableInfoHelper.getTableInfo(entityClass);
        if (existing != null) {
            return;
        }
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, entityClass);
    }

    @Nested
    @DisplayName("getKpiDetail KPI 明细聚合")
    class GetKpiDetail {

        /**
         * KPI 趋势天数，与 DashboardService.KPI_TREND_DAYS 保持一致。
         */
        private static final int TREND_DAYS = 14;

        /**
         * 计算以 {@code today} 结尾、连续 TREND_DAYS 天的期望日期序列（升序）。
         *
         * @param   today
         *          趋势窗口末日
         * @return  期望日期序列
         */
        private List<String> expectedTrendDates(LocalDate today) {
            LocalDate start = today.minusDays(TREND_DAYS - 1);
            List<String> dates = new ArrayList<>(TREND_DAYS);
            for (int i = 0; i < TREND_DAYS; i++) {
                dates.add(start.plusDays(i).format(DateTimeFormatter.ISO_LOCAL_DATE));
            }
            return dates;
        }

        /**
         * DashboardService 在调用内部读取系统时钟且不可注入；调用期间跨过午夜时趋势窗口会整体后移，
         * 与调用前计算的期望日期不再对应，此时跳过该用例而不是误报失败。
         *
         * @param   dateBeforeCall
         *          调用前读取的日期
         */
        private void assumeSameDay(LocalDate dateBeforeCall) {
            assumeTrue(dateBeforeCall.equals(LocalDate.now()), "调用期间跨过午夜，趋势窗口日期已变化");
        }

        @Test
        @DisplayName("趋势按日期升序补齐恰 14 天，首尾日期正确，缺数据的天补 0")
        void getKpiDetail_shouldFillContinuous14Days() {
            LocalDate today = LocalDate.now();
            List<String> dates = expectedTrendDates(today);
            when(dashboardTrendMapper.countDailyNewUser(anyString(), any())).thenReturn(List.of(
                    new DashboardTrendItem(dates.get(0), 1L),
                    new DashboardTrendItem(dates.get(TREND_DAYS - 1), 4L)));
            when(dashboardTrendMapper.countDailyNewShare(anyString())).thenReturn(List.of());
            when(dashboardTrendMapper.countDailyNewShortLink(anyString())).thenReturn(List.of(
                    new DashboardTrendItem(dates.get(5), 7L)));

            DashboardKpiDetailResult result = dashboardService.getKpiDetail();
            assumeSameDay(today);

            assertEquals(TREND_DAYS, result.getUserTrend().size());
            assertEquals(dates.get(0), result.getUserTrend().get(0).getDate());
            assertEquals(dates.get(TREND_DAYS - 1), result.getUserTrend().get(TREND_DAYS - 1).getDate());
            assertTrendAscending(result.getUserTrend());

            assertEquals(1L, result.getUserTrend().get(0).getCount());
            assertEquals(4L, result.getUserTrend().get(TREND_DAYS - 1).getCount());
            for (int i = 1; i < TREND_DAYS - 1; i++) {
                assertEquals(0L, result.getUserTrend().get(i).getCount(),
                        "缺数据的天应补 0, index=" + i);
            }

            assertEquals(TREND_DAYS, result.getShareTrend().size());
            for (DashboardTrendItem item : result.getShareTrend()) {
                assertEquals(0L, item.getCount());
            }

            assertEquals(TREND_DAYS, result.getShortTrend().size());
            assertEquals(7L, result.getShortTrend().get(5).getCount());
            assertEquals(0L, result.getShortTrend().get(0).getCount());
            assertEquals(dates.get(5), result.getShortTrend().get(5).getDate());
        }

        @Test
        @DisplayName("SQL 趋势返回 null 时各趋势仍补齐为 14 天全 0")
        void getKpiDetail_nullTrendRows_shouldReturn14ZeroDays() {
            when(dashboardTrendMapper.countDailyNewUser(anyString(), any())).thenReturn(null);
            when(dashboardTrendMapper.countDailyNewShare(anyString())).thenReturn(null);
            when(dashboardTrendMapper.countDailyNewShortLink(anyString())).thenReturn(null);

            DashboardKpiDetailResult result = dashboardService.getKpiDetail();

            assertEquals(TREND_DAYS, result.getUserTrend().size());
            assertEquals(TREND_DAYS, result.getShareTrend().size());
            assertEquals(TREND_DAYS, result.getShortTrend().size());
            for (DashboardTrendItem item : result.getUserTrend()) {
                assertEquals(0L, item.getCount());
            }
        }

        @Test
        @DisplayName("趋势项 count 为 null 时归一为 0")
        void getKpiDetail_trendCountNull_shouldNormalizeToZero() {
            LocalDate today = LocalDate.now();
            List<String> dates = expectedTrendDates(today);
            when(dashboardTrendMapper.countDailyNewUser(anyString(), any())).thenReturn(List.of(
                    new DashboardTrendItem(dates.get(0), null)));
            when(dashboardTrendMapper.countDailyNewShare(anyString())).thenReturn(List.of());
            when(dashboardTrendMapper.countDailyNewShortLink(anyString())).thenReturn(List.of());

            DashboardKpiDetailResult result = dashboardService.getKpiDetail();
            assumeSameDay(today);

            assertEquals(0L, result.getUserTrend().get(0).getCount());
        }

        /**
         * 断言趋势按日期严格升序。
         *
         * @param   trend
         *          待断言趋势
         */
        private void assertTrendAscending(List<DashboardTrendItem> trend) {
            for (int i = 1; i < trend.size(); i++) {
                String prev = trend.get(i - 1).getDate();
                String curr = trend.get(i).getDate();
                assertTrue(prev.compareTo(curr) < 0,
                        "趋势应按日期升序: " + prev + " 应早于 " + curr);
            }
        }

    }

}