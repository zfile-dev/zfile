package im.zhaojun.zfile.module.dashboard.mapper;

import im.zhaojun.zfile.module.dashboard.model.result.DashboardTrendItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

/**
 * 仪表盘趋势统计 Mapper.
 *
 * @author zhaojun
 */
@Mapper
public interface DashboardTrendMapper {

    /**
     * 统计每天新增用户数.
     *
     * @param   startTime
     *          统计起始时间，格式 yyyy-MM-dd HH:mm:ss
     * @param   virtualUserIds
     *          不计入统计的虚拟用户 ID
     * @return  每天新增用户数列表，仅包含有数据的日期
     */
    List<DashboardTrendItem> countDailyNewUser(@Param("startTime") String startTime,
                                               @Param("virtualUserIds") Collection<Integer> virtualUserIds);

    /**
     * 统计每天新增分享数.
     *
     * @param   startTime
     *          统计起始时间，格式 yyyy-MM-dd HH:mm:ss
     * @return  每天新增分享数列表，仅包含有数据的日期
     */
    List<DashboardTrendItem> countDailyNewShare(@Param("startTime") String startTime);

    /**
     * 统计每天新增短链数.
     *
     * @param   startTime
     *          统计起始时间，格式 yyyy-MM-dd HH:mm:ss
     * @return  每天新增短链数列表，仅包含有数据的日期
     */
    List<DashboardTrendItem> countDailyNewShortLink(@Param("startTime") String startTime);

}