package im.zhaojun.zfile.module.dashboard.mapper;

import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import im.zhaojun.zfile.core.config.mybatis.MyDatabaseIdProvider;
import im.zhaojun.zfile.module.dashboard.model.result.DashboardTrendItem;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@link DashboardTrendMapper} SQLite 集成测试.
 *
 * @author zhaojun
 */
@SpringBootTest(
        classes = DashboardTrendMapperIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@Transactional
@DisplayName("DashboardTrendMapper SQLite 集成测试")
class DashboardTrendMapperIntegrationTest {

    private static final String TREND_DATE = "2099-01-02";

    private static final String START_TIME = "2099-01-01 00:00:00";

    @Autowired
    private DashboardTrendMapper dashboardTrendMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("用户、分享和短链趋势 SQL 按日期聚合并排除虚拟用户")
    void countDailyNew_allResources_shouldGroupByDateAndExcludeVirtualUsers() {
        long timestamp = Date.from(LocalDateTime.of(2099, 1, 2, 12, 0)
                .atZone(ZoneId.systemDefault()).toInstant()).getTime();
        String suffix = UUID.randomUUID().toString().replace("-", "");
        jdbcTemplate.update("insert into `user`(username, create_time) values (?, ?)",
                "dashboard-user-" + suffix, timestamp);
        jdbcTemplate.update("update `user` set create_time = ? where id in (-1, 0, 2)", timestamp);
        jdbcTemplate.update("insert into share_link(share_key, create_date) values (?, ?)",
                "dashboard-share-" + suffix, timestamp);
        jdbcTemplate.update("insert into short_link(short_key, create_date) values (?, ?)",
                "dashboard-short-" + suffix, timestamp);

        assertTestDate(dashboardTrendMapper.countDailyNewUser(START_TIME, UserConstant.VIRTUAL_USER_IDS));
        assertTestDate(dashboardTrendMapper.countDailyNewShare(START_TIME));
        assertTestDate(dashboardTrendMapper.countDailyNewShortLink(START_TIME));
    }

    private void assertTestDate(List<DashboardTrendItem> trend) {
        DashboardTrendItem testDateTrend = trend.stream()
                .filter(item -> TREND_DATE.equals(item.getDate()))
                .findFirst()
                .orElseThrow();
        assertEquals(1L, testDateTrend.getCount());
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan(basePackageClasses = DashboardTrendMapper.class)
    @Import({
            DataSourceBeanPostProcessor.class,
            MyDatabaseIdProvider.class
    })
    static class TestApplication {
    }

}