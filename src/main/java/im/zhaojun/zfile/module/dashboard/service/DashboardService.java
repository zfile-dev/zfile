package im.zhaojun.zfile.module.dashboard.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import im.zhaojun.zfile.core.util.DateUtils;
import im.zhaojun.zfile.module.dashboard.mapper.DashboardTrendMapper;
import im.zhaojun.zfile.module.dashboard.model.result.DashboardKpiDetailResult;
import im.zhaojun.zfile.module.dashboard.model.result.DashboardOverviewResult;
import im.zhaojun.zfile.module.dashboard.model.result.DashboardTrendItem;
import im.zhaojun.zfile.module.link.mapper.ShortLinkMapper;
import im.zhaojun.zfile.module.link.util.LinkListQuerySupport;
import im.zhaojun.zfile.module.link.model.entity.ShortLink;
import im.zhaojun.zfile.module.share.mapper.ShareLinkMapper;
import im.zhaojun.zfile.module.share.model.entity.ShareLink;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceMapper;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.entity.User;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 查询仪表盘资源数量和指标明细。
 *
 * @author zhaojun
 */
@Service
public class DashboardService {

    /**
     * KPI sparkline 趋势的天数（含今天）.
     */
    private static final int KPI_TREND_DAYS = 14;

    /**
     * KPI 近期新增用户统计的天数（含今天）.
     */
    private static final int USER_WEEKLY_DAYS = 7;

    @Resource
    private StorageSourceMapper storageSourceMapper;

    @Resource
    private UserMapper userMapper;

    @Resource
    private ShareLinkMapper shareLinkMapper;

    @Resource
    private ShortLinkMapper shortLinkMapper;

    @Resource
    private DashboardTrendMapper dashboardTrendMapper;

    /**
     * 获取仪表盘资源计数概览.
     *
     * @return  包含存储源、用户、分享、短链总数的概览结果
     */
    public DashboardOverviewResult getOverview() {
        DashboardOverviewResult result = new DashboardOverviewResult();
        result.setStorageCount(storageSourceMapper.selectCount(null));
        result.setUserCount(userMapper.selectCount(buildUserCountQuery()));
        result.setShareCount(shareLinkMapper.selectCount(null));
        result.setShortLinkCount(shortLinkMapper.selectCount(null));
        return result;
    }

    /**
     * 查询仪表盘指标明细及趋势窗口内的每日新增数。
     *
     * @return  KPI 明细聚合结果
     */
    public DashboardKpiDetailResult getKpiDetail() {
        Date now = new Date();
        // 趋势窗口含今天共 KPI_TREND_DAYS 天，从首日 0 点开始
        Date trendStart = DateUtils.beginOfDay(offsetDay(now, -(KPI_TREND_DAYS - 1)));
        String trendStartTime = DateUtils.formatDateTime(trendStart);

        DashboardKpiDetailResult result = new DashboardKpiDetailResult();

        result.setStorageEnabledCount(countStorageByEnable(true));
        result.setStorageDisabledCount(countStorageByEnable(false));

        Date weeklyStart = DateUtils.beginOfDay(offsetDay(now, -(USER_WEEKLY_DAYS - 1)));
        result.setUserWeeklyNewCount(countUserCreatedSince(weeklyStart));
        result.setUserTrend(fillTrend(
                dashboardTrendMapper.countDailyNewUser(trendStartTime, UserConstant.VIRTUAL_USER_IDS), trendStart));

        result.setShareValidCount(countValidShare(now));
        result.setShareTrend(fillTrend(dashboardTrendMapper.countDailyNewShare(trendStartTime), trendStart));

        result.setShortTodayNewCount(countShortCreatedSince(DateUtils.beginOfDay(now)));
        result.setShortTrend(fillTrend(dashboardTrendMapper.countDailyNewShortLink(trendStartTime), trendStart));

        return result;
    }

    /**
     * 按启用状态统计存储源数量.
     *
     * @param   enable
     *          true 统计启用存储源，false 统计禁用存储源
     * @return  符合状态的存储源数量
     */
    private Long countStorageByEnable(boolean enable) {
        LambdaQueryWrapper<StorageSource> queryWrapper = new LambdaQueryWrapper<StorageSource>()
                .eq(StorageSource::getEnable, enable);
        return storageSourceMapper.selectCount(queryWrapper);
    }

    /**
     * 统计 create_time 不早于指定时间的新增用户数.
     *
     * @param   since
     *          统计起始时间（含）
     * @return  起始时间至今的新增用户数
     */
    private Long countUserCreatedSince(Date since) {
        LambdaQueryWrapper<User> queryWrapper = buildUserCountQuery()
                .ge(User::getCreateTime, since);
        return userMapper.selectCount(queryWrapper);
    }

    /**
     * 构建业务用户统计条件，排除 {@link UserConstant#VIRTUAL_USER_IDS} 中的虚拟用户.
     *
     * @return  业务用户统计查询条件
     */
    private LambdaQueryWrapper<User> buildUserCountQuery() {
        return new LambdaQueryWrapper<User>()
                .notIn(User::getId, UserConstant.VIRTUAL_USER_IDS);
    }

    /**
     * 统计有效分享数（未过期）.
     *
     * <p>有效定义：未设置过期时间（expire_date 为 null）或过期时间晚于当前。
     *
     * @param   now
     *          当前时间
     * @return  有效分享数
     */
    private Long countValidShare(Date now) {
        LambdaQueryWrapper<ShareLink> queryWrapper = new LambdaQueryWrapper<>();
        LinkListQuerySupport.applyActive(queryWrapper, ShareLink::getExpireDate, now);
        return shareLinkMapper.selectCount(queryWrapper);
    }

    /**
     * 统计 create_date 不早于指定时间的新增短链数.
     *
     * @param   since
     *          统计起始时间（含）
     * @return  起始时间至今的新增短链数
     */
    private Long countShortCreatedSince(Date since) {
        LambdaQueryWrapper<ShortLink> queryWrapper = new LambdaQueryWrapper<ShortLink>()
                .ge(ShortLink::getCreateDate, since);
        return shortLinkMapper.selectCount(queryWrapper);
    }

    /**
     * 将 SQL 聚合结果补齐为连续 {@link #KPI_TREND_DAYS} 天的趋势.
     *
     * @param   rows
     *          SQL 聚合结果，可能缺失部分天，date 为 yyyy-MM-dd
     * @param   trendStart
     *          趋势首日（14 天前的 0 点）
     * @return  补齐后的连续 14 天趋势，按日期升序
     */
    private List<DashboardTrendItem> fillTrend(List<DashboardTrendItem> rows, Date trendStart) {
        Map<String, Long> countByDate = new LinkedHashMap<>();
        if (rows != null) {
            for (DashboardTrendItem row : rows) {
                if (row != null && row.getDate() != null) {
                    countByDate.put(row.getDate(), row.getCount() == null ? 0L : row.getCount());
                }
            }
        }

        List<DashboardTrendItem> trend = new ArrayList<>(KPI_TREND_DAYS);
        for (int i = 0; i < KPI_TREND_DAYS; i++) {
            String date = DateUtils.format(offsetDay(trendStart, i), DateUtils.NORM_DATE_PATTERN);
            trend.add(new DashboardTrendItem(date, countByDate.getOrDefault(date, 0L)));
        }
        return trend;
    }

    /**
     * 在指定日期基础上偏移天数.
     *
     * @param   date
     *          基准日期
     * @param   days
     *          偏移天数，负数表示往前推
     * @return  偏移后的日期
     */
    private Date offsetDay(Date date, int days) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(date);
        calendar.add(Calendar.DAY_OF_MONTH, days);
        return calendar.getTime();
    }

}