package im.zhaojun.zfile.core.config.security;

import cn.dev33.satoken.dao.SaTokenDao;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import im.zhaojun.zfile.core.config.security.mapper.SaTokenDataMapper;
import im.zhaojun.zfile.core.config.security.model.SaTokenData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 数据库版 Sa-Token DAO 集成测试。
 *
 * @author zhaojun
 */
@SpringBootTest(
        classes = SaTokenDaoDatabaseJacksonIntegrationTest.TestApplication.class,
        webEnvironment = WebEnvironment.NONE)
@ActiveProfiles("test")
@DisplayName("数据库版 Sa-Token DAO 集成测试")
class SaTokenDaoDatabaseJacksonIntegrationTest {

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan("im.zhaojun.zfile.core.config.security.mapper")
    @Import({
            DataSourceBeanPostProcessor.class,
            SaTokenDaoDatabaseJackson.class
    })
    static class TestApplication {
    }

    @Autowired
    private SaTokenDao saTokenDao;

    @Autowired
    private SaTokenDaoDatabaseJackson saTokenDaoDatabaseJackson;

    @Autowired
    private SaTokenDataMapper saTokenDataMapper;

    @AfterEach
    void tearDown() {
        saTokenDataMapper.delete(new QueryWrapper<>());
    }

    @Test
    @DisplayName("字符串会话数据可落库并读取")
    void set_thenGet_shouldPersistInDatabase() {
        saTokenDao.set("satoken:test:string", "value", 60);

        SaTokenData data = saTokenDataMapper.selectById("satoken:test:string");

        assertEquals("value", data.getValueText());
        assertEquals("value", saTokenDao.get("satoken:test:string"));
    }

    @Test
    @DisplayName("Session 对象会话数据可落库并读取")
    void setObject_thenGetObject_shouldPersistInDatabase() {
        SaSessionForJacksonCustomized session = new SaSessionForJacksonCustomized("session-id");
        session.setLoginId(1);

        saTokenDao.setObject("satoken:test:session", session, 60);

        Object value = saTokenDao.getObject("satoken:test:session");

        SaSessionForJacksonCustomized result = assertInstanceOf(SaSessionForJacksonCustomized.class, value);
        assertEquals("session-id", result.getId());
        assertEquals(1, result.getLoginId());
    }

    @Test
    @DisplayName("清理过期数据只删除已到期行，保留未到期和永不过期的行")
    void cleanExpiredData_removesOnlyExpiredRows() {
        long now = System.currentTimeMillis();
        insertRaw("satoken:test:expired", now - 60_000);
        insertRaw("satoken:test:alive", now + 3_600_000);
        insertRaw("satoken:test:forever", -1L);

        saTokenDaoDatabaseJackson.cleanExpiredData();

        assertNull(saTokenDataMapper.selectById("satoken:test:expired"));
        assertNotNull(saTokenDataMapper.selectById("satoken:test:alive"));
        assertNotNull(saTokenDataMapper.selectById("satoken:test:forever"));
    }

    private void insertRaw(String key, long expireTime) {
        SaTokenData data = new SaTokenData();
        data.setKeyName(key);
        data.setValueText("v");
        data.setValueType("STRING");
        data.setExpireTime(expireTime);
        data.setCreateTime(new Date());
        data.setUpdateTime(new Date());
        saTokenDataMapper.insert(data);
    }

}