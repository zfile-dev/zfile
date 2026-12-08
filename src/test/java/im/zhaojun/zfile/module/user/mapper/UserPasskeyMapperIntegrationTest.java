package im.zhaojun.zfile.module.user.mapper;

import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import im.zhaojun.zfile.core.config.mybatis.MyDatabaseIdProvider;
import im.zhaojun.zfile.module.user.model.entity.UserPasskey;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Date;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@link UserPasskeyMapper} SQLite 集成测试。
 *
 * @author zhaojun
 */
@SpringBootTest(
        classes = UserPasskeyMapperIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@Transactional
@DisplayName("UserPasskeyMapper SQLite 集成测试")
class UserPasskeyMapperIntegrationTest {

    private static final Integer USER_ID = 98001;

    private static final Date LAST_USED_AT = Date.from(Instant.parse("2026-01-02T03:04:05Z"));

    @Autowired
    private UserPasskeyMapper userPasskeyMapper;

    @ParameterizedTest(name = "[{index}] 已存 {0}，本次 {1} -> 更新 {2} 行")
    @CsvSource({
            "0, 0, 1, 0",
            "5, 7, 1, 7",
            "7, 7, 0, 7",
            "7, 5, 0, 7",
            "7, 0, 0, 7"
    })
    @DisplayName("签名计数均为 0 或本次计数递增时写入计数和最后使用时间，否则不修改凭证")
    void updateSignCountAndLastUsedAt_followsSignCounterRule(long storedSignCount, long signCount,
                                                             int expectedRows, long expectedSignCount) {
        String credentialId = insertPasskey(storedSignCount);

        int rows = userPasskeyMapper.updateSignCountAndLastUsedAt(credentialId, USER_ID, signCount, LAST_USED_AT);

        UserPasskey stored = userPasskeyMapper.findByCredentialId(credentialId);
        assertEquals(expectedRows, rows);
        assertEquals(expectedSignCount, stored.getSignCount());
        assertEquals(expectedRows == 1 ? LAST_USED_AT : null, stored.getLastUsedAt());
    }

    private String insertPasskey(long signCount) {
        UserPasskey passkey = new UserPasskey();
        passkey.setUserId(USER_ID);
        passkey.setCredentialId("credential-" + UUID.randomUUID());
        passkey.setPublicKeyCose(new byte[] {1, 2, 3});
        passkey.setSignCount(signCount);
        passkey.setCreatedAt(new Date());
        userPasskeyMapper.insert(passkey);
        return passkey.getCredentialId();
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan(basePackageClasses = UserPasskeyMapper.class)
    @Import({
            DataSourceBeanPostProcessor.class,
            MyDatabaseIdProvider.class
    })
    static class TestApplication {
    }

}