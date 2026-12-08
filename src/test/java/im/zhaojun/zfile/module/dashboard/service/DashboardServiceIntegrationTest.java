package im.zhaojun.zfile.module.dashboard.service;

import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import im.zhaojun.zfile.core.config.mybatis.MyBatisPlusConfig;
import im.zhaojun.zfile.core.config.mybatis.MyDatabaseIdProvider;
import im.zhaojun.zfile.module.dashboard.mapper.DashboardTrendMapper;
import im.zhaojun.zfile.module.dashboard.model.result.DashboardKpiDetailResult;
import im.zhaojun.zfile.module.dashboard.model.result.DashboardOverviewResult;
import im.zhaojun.zfile.module.link.mapper.ShortLinkMapper;
import im.zhaojun.zfile.module.log.mapper.LoginLogMapper;
import im.zhaojun.zfile.module.share.mapper.ShareLinkMapper;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceMapper;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import org.junit.jupiter.api.BeforeEach;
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

import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * {@link DashboardService} SQLite 集成测试，验证各项计数的查询条件。
 *
 * @author zhaojun
 */
@SpringBootTest(
        classes = DashboardServiceIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@Transactional
@DisplayName("DashboardService SQLite 集成测试")
class DashboardServiceIntegrationTest {

    private static final long DAY_MILLIS = Duration.ofDays(1).toMillis();

    @Autowired
    private DashboardService dashboardService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void clearTables() {
        jdbcTemplate.update("delete from storage_source");
        jdbcTemplate.update("delete from `user`");
        jdbcTemplate.update("delete from share_link");
        jdbcTemplate.update("delete from short_link");
    }

    @Test
    @DisplayName("资源概览统计各资源总数，用户数排除虚拟用户")
    void getOverview_shouldCountAllResourcesAndExcludeVirtualUsers() {
        long now = System.currentTimeMillis();
        insertStorage(true);
        UserConstant.VIRTUAL_USER_IDS.forEach(id -> insertUser(id, now));
        insertUser(1001, now);
        insertUser(1002, now);
        insertShare(null);
        insertShare(null);
        insertShortLink(now);
        insertShortLink(now);
        insertShortLink(now);

        DashboardOverviewResult result = dashboardService.getOverview();

        assertEquals(1L, result.getStorageCount());
        assertEquals(2L, result.getUserCount());
        assertEquals(2L, result.getShareCount());
        assertEquals(3L, result.getShortLinkCount());
    }

    @Test
    @DisplayName("指标明细按启用状态、近 7 天新增业务用户、未过期分享和今日新增短链计数")
    void getKpiDetail_shouldCountByEnableCreateTimeAndExpiry() {
        LocalDate today = LocalDate.now();
        long now = System.currentTimeMillis();
        insertStorage(true);
        insertStorage(true);
        insertStorage(false);
        insertUser(1001, now);
        insertUser(1002, now - 6 * DAY_MILLIS);
        insertUser(1003, now - 8 * DAY_MILLIS);
        UserConstant.VIRTUAL_USER_IDS.forEach(id -> insertUser(id, now));
        insertShare(null);
        insertShare(new Timestamp(now + DAY_MILLIS));
        insertShare(new Timestamp(now - DAY_MILLIS));
        insertShortLink(now);
        insertShortLink(now - 2 * DAY_MILLIS);

        DashboardKpiDetailResult result = dashboardService.getKpiDetail();
        assumeTrue(today.equals(LocalDate.now()), "调用期间跨过午夜，今日与近 7 天的统计窗口已变化");

        assertEquals(2L, result.getStorageEnabledCount());
        assertEquals(1L, result.getStorageDisabledCount());
        assertEquals(2L, result.getUserWeeklyNewCount());
        assertEquals(2L, result.getShareValidCount());
        assertEquals(1L, result.getShortTodayNewCount());
    }

    private void insertStorage(boolean enable) {
        jdbcTemplate.update("insert into storage_source(name, type, enable) values (?, ?, ?)",
                "dashboard-storage", "local", enable);
    }

    private void insertUser(int id, long createTime) {
        jdbcTemplate.update("insert into `user`(id, username, create_time) values (?, ?, ?)",
                id, "dashboard-user-" + id, new Timestamp(createTime));
    }

    private void insertShare(Timestamp expireDate) {
        jdbcTemplate.update("insert into share_link(share_key, create_date, expire_date) values (?, ?, ?)",
                "dashboard-share-" + System.nanoTime(), new Timestamp(System.currentTimeMillis()), expireDate);
    }

    private void insertShortLink(long createDate) {
        jdbcTemplate.update("insert into short_link(short_key, create_date) values (?, ?)",
                "dashboard-short-" + System.nanoTime(), new Timestamp(createDate));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan(basePackageClasses = {
            DashboardTrendMapper.class,
            StorageSourceMapper.class,
            UserMapper.class,
            ShareLinkMapper.class,
            ShortLinkMapper.class,
            LoginLogMapper.class
    })
    @Import({
            DataSourceBeanPostProcessor.class,
            MyDatabaseIdProvider.class,
            MyBatisPlusConfig.class,
            DashboardService.class,
            DashboardSecurityQueryService.class,
            DefaultSecurityOverviewContributor.class
    })
    static class TestApplication {
    }

}