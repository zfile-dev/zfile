package im.zhaojun.zfile.module.dashboard.service;

import im.zhaojun.zfile.module.dashboard.model.result.SecurityOverviewResult;

import java.util.Date;

/**
 * 向仪表盘安全概览补充登录统计以外的安全指标。
 *
 * @author zhaojun
 */
public interface SecurityOverviewContributor {

    /**
     * 写入补充指标。
     *
     * @param   result
     *          已填充登录统计的安全概览
     * @param   todayBegin
     *          今日 0 点，按天统计的指标以此为下界
     */
    void contribute(SecurityOverviewResult result, Date todayBegin);

}