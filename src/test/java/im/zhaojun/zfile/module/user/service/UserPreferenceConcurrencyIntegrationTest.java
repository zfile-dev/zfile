package im.zhaojun.zfile.module.user.service;

import tools.jackson.databind.ObjectMapper;
import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import im.zhaojun.zfile.core.config.mybatis.MyDatabaseIdProvider;
import im.zhaojun.zfile.module.user.mapper.UserPreferenceMapper;
import im.zhaojun.zfile.module.user.model.entity.UserPreference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 用户偏好 SQLite 并发写入集成测试。
 *
 * @author zhaojun
 */
@SpringBootTest(
        classes = UserPreferenceConcurrencyIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@DisplayName("用户偏好 SQLite 并发写入测试")
class UserPreferenceConcurrencyIntegrationTest {

    private static final Integer TEST_USER_ID = 99001;

    private static final int CONCURRENT_REQUESTS = 12;

    @Autowired
    private UserPreferenceService userPreferenceService;

    @Autowired
    private UserPreferenceMapper userPreferenceMapper;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DataSource dataSource;

    @BeforeEach
    void setUp() {
        clearTestData();
    }

    @AfterEach
    void tearDown() {
        clearTestData();
    }

    @Test
    @DisplayName("多个标签页同时批量保存不应出现 SQLite 写锁错误")
    void batchSave_concurrentRequests_shouldSerializeAndUpsert() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(CONCURRENT_REQUESTS);
        CountDownLatch ready = new CountDownLatch(CONCURRENT_REQUESTS);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Object>> futures = java.util.stream.IntStream.range(0, CONCURRENT_REQUESTS)
                    .mapToObj(index -> executor.submit(() -> {
                        ready.countDown();
                        assertTrue(start.await(5, TimeUnit.SECONDS));
                        userPreferenceService.batchSave(TEST_USER_ID, Map.of(
                                "zfile-editor-theme", objectMapper.valueToTree("theme-" + index),
                                "zfile-editor-line-numbers", objectMapper.valueToTree(index % 2 == 0),
                                "zfile-admin-sidebar-collapsed", objectMapper.valueToTree(index % 3 == 0)
                        ));
                        return null;
                    }))
                    .toList();

            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            for (Future<?> future : futures) {
                future.get(10, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }

        List<UserPreference> saved = userPreferenceMapper.listByUserId(TEST_USER_ID);
        assertEquals(3, saved.size());
        assertEquals(3, saved.stream().map(UserPreference::getPreferenceKey).distinct().count());
    }

    @Test
    @DisplayName("其他写事务短暂持锁时偏好保存应等待后成功")
    void batchSave_otherWriterHoldsLock_shouldWaitAndSucceed() throws Exception {
        userPreferenceService.batchSave(
                TEST_USER_ID, Map.of("zfile-editor-theme", objectMapper.valueToTree("before-lock")));
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch lockAcquired = new CountDownLatch(1);
        CountDownLatch releaseLock = new CountDownLatch(1);
        try {
            Future<?> blocker = executor.submit(() -> holdDatabaseWriteLock(lockAcquired, releaseLock));
            assertTrue(lockAcquired.await(5, TimeUnit.SECONDS));

            CountDownLatch saveStarted = new CountDownLatch(1);
            Future<?> save = executor.submit(() -> {
                saveStarted.countDown();
                userPreferenceService.batchSave(
                        TEST_USER_ID, Map.of("zfile-editor-theme", objectMapper.valueToTree("after-lock")));
            });
            assertTrue(saveStarted.await(5, TimeUnit.SECONDS));
            assertFalse(save.isDone(), "写锁释放前偏好保存不应完成");

            releaseLock.countDown();
            blocker.get(5, TimeUnit.SECONDS);
            save.get(5, TimeUnit.SECONDS);
        } finally {
            releaseLock.countDown();
            executor.shutdownNow();
        }

        UserPreference saved = userPreferenceMapper.listByUserId(TEST_USER_ID).stream()
                .filter(preference -> "zfile-editor-theme".equals(preference.getPreferenceKey()))
                .findFirst()
                .orElseThrow();
        assertEquals("\"after-lock\"", saved.getPreferenceValue());
    }

    private void holdDatabaseWriteLock(CountDownLatch lockAcquired, CountDownLatch releaseLock) {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "update user_preference set update_time = update_time where user_id = ?")) {
            connection.setAutoCommit(false);
            statement.setInt(1, TEST_USER_ID);
            statement.executeUpdate();
            lockAcquired.countDown();
            assertTrue(releaseLock.await(5, TimeUnit.SECONDS));
            connection.commit();
        } catch (Exception e) {
            throw new IllegalStateException("持有 SQLite 写锁失败", e);
        }
    }

    private void clearTestData() {
        userPreferenceMapper.delete(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<UserPreference>()
                        .eq(UserPreference::getUserId, TEST_USER_ID));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan(basePackageClasses = UserPreferenceMapper.class)
    @Import({
            DataSourceBeanPostProcessor.class,
            MyDatabaseIdProvider.class,
            UserPreferenceService.class
    })
    static class TestApplication {
    }

}