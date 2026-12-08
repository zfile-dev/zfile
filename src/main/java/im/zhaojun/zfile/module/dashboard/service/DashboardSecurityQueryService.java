package im.zhaojun.zfile.module.dashboard.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import im.zhaojun.zfile.core.util.DateUtils;
import im.zhaojun.zfile.module.dashboard.model.result.SecurityOverviewResult;
import im.zhaojun.zfile.module.log.mapper.LoginLogMapper;
import im.zhaojun.zfile.module.log.model.entity.LoginLog;
import im.zhaojun.zfile.module.user.aspect.LoginLogAdvisor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * 管理后台仪表盘安全概览查询服务.
 *
 * <p>聚合登录日志等只读数据。
 *
 * @author zhaojun
 */
@Service
@RequiredArgsConstructor
public class DashboardSecurityQueryService {

    /**
     * 安全概览最近登录记录的取样条数.
     */
    private static final int RECENT_LOGIN_LIMIT = 5;

    private final LoginLogMapper loginLogMapper;

    private final SecurityOverviewContributor securityOverviewContributor;

    /**
     * 汇总仪表盘的登录安全数据，其余安全指标由 {@link SecurityOverviewContributor} 补充。
     *
     * @return  安全概览结果
     */
    public SecurityOverviewResult getSecurityOverview() {
        SecurityOverviewResult result = new SecurityOverviewResult();

        Date todayBegin = DateUtils.beginOfDay(new Date());

        result.setTodayLoginCount(countTodayLoginByResult(todayBegin, true));
        result.setTodayLoginFailCount(countTodayLoginByResult(todayBegin, false));
        result.setRecentLogins(listRecentLogins());
        securityOverviewContributor.contribute(result, todayBegin);
        return result;
    }

    /**
     * 按登录结果统计今日条数；成功记录使用固定结果值，失败记录保存异常消息。
     *
     * @param   todayBegin
     *          今日 0 点，用于 create_time 下界过滤
     * @param   success
     *          true 统计登录成功，false 统计登录失败
     * @return  今日符合条件的登录条数
     */
    private Long countTodayLoginByResult(Date todayBegin, boolean success) {
        LambdaQueryWrapper<LoginLog> queryWrapper = new LambdaQueryWrapper<LoginLog>()
                .ge(LoginLog::getCreateTime, todayBegin);
        if (success) {
            queryWrapper.eq(LoginLog::getResult, LoginLogAdvisor.DEFAULT_LOGIN_SUCCESS_RESULT);
        } else {
            queryWrapper.ne(LoginLog::getResult, LoginLogAdvisor.DEFAULT_LOGIN_SUCCESS_RESULT);
        }
        return loginLogMapper.selectCount(queryWrapper);
    }

    /**
     * 按创建时间倒序取最近 {@link #RECENT_LOGIN_LIMIT} 条登录记录.
     *
     * @return  最近登录记录列表，无记录时为空列表
     */
    private List<SecurityOverviewResult.RecentLoginItem> listRecentLogins() {
        LambdaQueryWrapper<LoginLog> queryWrapper = new LambdaQueryWrapper<LoginLog>()
                .orderByDesc(LoginLog::getCreateTime, LoginLog::getId)
                .last("limit " + RECENT_LOGIN_LIMIT);
        List<LoginLog> loginLogs = loginLogMapper.selectList(queryWrapper);
        List<SecurityOverviewResult.RecentLoginItem> items = new ArrayList<>(loginLogs.size());
        for (LoginLog loginLog : loginLogs) {
            items.add(toRecentLoginItem(loginLog));
        }
        return items;
    }

    /**
     * 将单条登录日志转换为安全概览列表项，仅复制用户名、IP、UA、时间和结果，不包含密码等敏感字段.
     *
     * @param   loginLog
     *          登录日志实体
     * @return  安全概览最近登录列表项
     */
    private SecurityOverviewResult.RecentLoginItem toRecentLoginItem(LoginLog loginLog) {
        SecurityOverviewResult.RecentLoginItem item = new SecurityOverviewResult.RecentLoginItem();
        item.setUsername(loginLog.getUsername());
        item.setIp(loginLog.getIp());
        item.setUserAgent(loginLog.getUserAgent());
        item.setLoginTime(loginLog.getCreateTime());
        item.setSuccess(LoginLogAdvisor.DEFAULT_LOGIN_SUCCESS_RESULT.equals(loginLog.getResult()));
        return item;
    }

}