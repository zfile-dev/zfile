package im.zhaojun.zfile.module.dashboard.service;

import im.zhaojun.zfile.module.dashboard.model.result.SecurityOverviewResult;
import im.zhaojun.zfile.module.user.aspect.LoginLogAdvisor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * {@link DashboardSecurityQueryService} SQLite 集成测试，验证登录统计条件和最近登录列表。
 *
 * @author zhaojun
 */
@SpringBootTest(
        classes = DashboardServiceIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@Transactional
@DisplayName("DashboardSecurityQueryService SQLite 集成测试")
class DashboardSecurityQueryServiceIntegrationTest {

    private static final long DAY_MILLIS = Duration.ofDays(1).toMillis();

    @Autowired
    private DashboardSecurityQueryService dashboardSecurityQueryService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void clearLoginLog() {
        jdbcTemplate.update("delete from login_log");
    }

    @Test
    @DisplayName("今日登录按结果分为成功和失败计数，不含今日以前的记录")
    void getSecurityOverview_shouldCountTodayLoginsByResult() {
        LocalDate today = LocalDate.now();
        long now = System.currentTimeMillis();
        insertLoginLog("alice", now, LoginLogAdvisor.DEFAULT_LOGIN_SUCCESS_RESULT);
        insertLoginLog("alice", now, LoginLogAdvisor.DEFAULT_LOGIN_SUCCESS_RESULT);
        insertLoginLog("bob", now, "密码错误");
        insertLoginLog("carol", now - 2 * DAY_MILLIS, LoginLogAdvisor.DEFAULT_LOGIN_SUCCESS_RESULT);
        insertLoginLog("carol", now - 2 * DAY_MILLIS, "密码错误");

        SecurityOverviewResult result = dashboardSecurityQueryService.getSecurityOverview();
        assumeTrue(today.equals(LocalDate.now()), "调用期间跨过午夜，今日统计窗口已变化");

        assertEquals(2L, result.getTodayLoginCount());
        assertEquals(1L, result.getTodayLoginFailCount());
    }

    @Test
    @DisplayName("最近登录按时间和 ID 倒序取 5 条，并按登录结果标记是否成功")
    void getSecurityOverview_shouldListLatestFiveLogins() {
        long now = System.currentTimeMillis();
        for (int i = 0; i < 6; i++) {
            insertLoginLog("user-" + i, now - (2 - i / 2) * 60_000L,
                    i == 4 ? "密码错误" : LoginLogAdvisor.DEFAULT_LOGIN_SUCCESS_RESULT);
        }

        List<SecurityOverviewResult.RecentLoginItem> recentLogins =
                dashboardSecurityQueryService.getSecurityOverview().getRecentLogins();

        assertEquals(List.of("user-5", "user-4", "user-3", "user-2", "user-1"),
                recentLogins.stream().map(SecurityOverviewResult.RecentLoginItem::getUsername).toList());
        assertTrue(recentLogins.get(0).getSuccess());
        assertFalse(recentLogins.get(1).getSuccess());
        assertEquals("ip-user-5", recentLogins.get(0).getIp());
        assertEquals("ua-user-5", recentLogins.get(0).getUserAgent());
    }

    private void insertLoginLog(String username, long createTime, String result) {
        jdbcTemplate.update("insert into login_log(username, ip, user_agent, create_time, result) values (?, ?, ?, ?, ?)",
                username, "ip-" + username, "ua-" + username, new Timestamp(createTime), result);
    }

}