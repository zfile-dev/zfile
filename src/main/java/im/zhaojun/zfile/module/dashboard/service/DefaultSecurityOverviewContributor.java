package im.zhaojun.zfile.module.dashboard.service;

import im.zhaojun.zfile.module.dashboard.model.result.SecurityOverviewResult;
import org.springframework.stereotype.Component;

import java.util.Date;

/**
 * 不补充安全指标的默认实现，没有其他 {@link SecurityOverviewContributor} 时生效。
 *
 * @author zhaojun
 */
@Component
public class DefaultSecurityOverviewContributor implements SecurityOverviewContributor {

    @Override
    public void contribute(SecurityOverviewResult result, Date todayBegin) {
    }

}