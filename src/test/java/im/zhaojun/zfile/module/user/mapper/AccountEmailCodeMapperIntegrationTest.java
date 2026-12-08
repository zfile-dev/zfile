package im.zhaojun.zfile.module.user.mapper;

import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import im.zhaojun.zfile.core.config.mybatis.MyDatabaseIdProvider;
import im.zhaojun.zfile.module.user.model.entity.AccountEmailCode;
import im.zhaojun.zfile.module.user.model.enums.AccountEmailCodePurpose;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

@SpringBootTest(classes = AccountEmailCodeMapperIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@Transactional
@DisplayName("AccountEmailCodeMapper SQLite 集成测试")
class AccountEmailCodeMapperIntegrationTest {

    @Autowired
    private AccountEmailCodeMapper mapper;

    @Test
    @DisplayName("重发复用记录 ID 后旧发送不能消费新验证码，新发送只能消费一次")
    void consume_resentCode_shouldOnlyConsumeCurrentSendOnce() {
        AccountEmailCode first = send("first-send");
        AccountEmailCode second = send("second-send");
        assertEquals(first.getId(), second.getId());
        Date consumedAt = new Date();

        assertEquals(0, mapper.consume(first.getId(), first.getRequestToken(), consumedAt));

        AccountEmailCode active = mapper.find(AccountEmailCodePurpose.RESET_PASSWORD, 98002);
        assertEquals("ACTIVE", active.getStatus());
        assertNull(active.getConsumedAt());
        assertEquals(1, mapper.consume(second.getId(), second.getRequestToken(), consumedAt));
        assertEquals(0, mapper.consume(second.getId(), second.getRequestToken(), new Date()));
        AccountEmailCode consumed = mapper.find(AccountEmailCodePurpose.RESET_PASSWORD, 98002);
        assertEquals("CONSUMED", consumed.getStatus());
        assertEquals(consumedAt, consumed.getConsumedAt());
    }

    @Test
    @DisplayName("重发后旧发送的失败次数不计入新验证码，新发送的失败次数仍可累加")
    void incrementAttempt_resentCode_shouldOnlyCountCurrentSend() {
        AccountEmailCode first = send("first-send");
        AccountEmailCode second = send("second-send");
        assertEquals(first.getId(), second.getId());

        assertEquals(0, mapper.incrementAttempt(first.getId(), first.getRequestToken(), 5));

        AccountEmailCode unchanged = mapper.find(AccountEmailCodePurpose.RESET_PASSWORD, 98002);
        assertEquals(0, unchanged.getAttemptCount());
        assertEquals("ACTIVE", unchanged.getStatus());
        assertEquals(1, mapper.incrementAttempt(second.getId(), second.getRequestToken(), 5));
        assertEquals(1, mapper.find(AccountEmailCodePurpose.RESET_PASSWORD, 98002).getAttemptCount());
    }

    private AccountEmailCode send(String token) {
        Date now = new Date();
        mapper.upsertPending(AccountEmailCodePurpose.RESET_PASSWORD, 98002, "user@example.com", token,
                "hash", "salt", new Date(now.getTime() + 60_000L), "127.0.0.1", now);
        mapper.activate(AccountEmailCodePurpose.RESET_PASSWORD, 98002, token);
        return mapper.find(AccountEmailCodePurpose.RESET_PASSWORD, 98002);
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan(basePackageClasses = AccountEmailCodeMapper.class)
    @Import({DataSourceBeanPostProcessor.class, MyDatabaseIdProvider.class})
    static class TestApplication {

    }

}