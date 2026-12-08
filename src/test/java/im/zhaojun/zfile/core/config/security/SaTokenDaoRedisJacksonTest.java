package im.zhaojun.zfile.core.config.security;

import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.fun.strategy.SaCreateSessionFunction;
import cn.dev33.satoken.strategy.SaStrategy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Redis 版 Sa-Token DAO")
class SaTokenDaoRedisJacksonTest {

    @Mock
    private StringRedisTemplate stringRedisTemplate;

    @Mock
    private ValueOperations<String, String> stringOps;

    @Mock
    private RedisTemplate<String, Object> objectRedisTemplate;

    @Mock
    private ValueOperations<String, Object> objectOps;

    private SaTokenDaoRedisJackson dao;

    private SaCreateSessionFunction originalCreateSession;

    @BeforeEach
    void setUp() {
        originalCreateSession = SaStrategy.instance.createSession;
        dao = new SaTokenDaoRedisJackson(stringRedisTemplate, objectRedisTemplate);
    }

    @AfterEach
    void tearDown() {
        SaStrategy.instance.createSession = originalCreateSession;
    }

    @Test
    @DisplayName("init 把 Session 生成策略切换为 Jackson 兼容的 Session，且重复 init 不再重置")
    void init_installsSessionStrategyOnce() {
        dao.init();

        assertInstanceOf(SaSessionForJacksonCustomized.class, SaStrategy.instance.createSession.apply("session-id"));
        SaCreateSessionFunction marker = id -> null;
        SaStrategy.instance.createSession = marker;
        dao.init();
        assertSame(marker, SaStrategy.instance.createSession);
    }

    @Nested
    @DisplayName("字符串读写")
    class StringValues {

        @ParameterizedTest
        @ValueSource(longs = {0, -2, -10})
        @DisplayName("超时为 0 或小于等于 -2 时不写入")
        void set_nonWritableTimeout_skipsWrite(long timeout) {
            dao.set("k", "v", timeout);

            verifyNoInteractions(stringRedisTemplate);
        }

        @Test
        @DisplayName("永不过期时不带 TTL 写入，否则按秒设置 TTL")
        void set_neverExpireVersusTtl() {
            when(stringRedisTemplate.opsForValue()).thenReturn(stringOps);

            dao.set("k1", "v1", SaTokenDao.NEVER_EXPIRE);
            dao.set("k2", "v2", 90);

            verify(stringOps).set("k1", "v1");
            verify(stringOps).set("k2", "v2", 90L, TimeUnit.SECONDS);
        }

        @Test
        @DisplayName("update 沿用原有 TTL 重新写入，键不存在时不写入")
        void update_keepsRemainingTtlAndSkipsMissingKey() {
            when(stringRedisTemplate.getExpire("exists")).thenReturn(120L);
            when(stringRedisTemplate.getExpire("missing")).thenReturn(-2L);
            when(stringRedisTemplate.opsForValue()).thenReturn(stringOps);

            dao.update("exists", "new");
            dao.update("missing", "new");

            verify(stringOps).set("exists", "new", 120L, TimeUnit.SECONDS);
            verifyNoMoreInteractions(stringOps);
        }

        @Test
        @DisplayName("update 永不过期的键时不带 TTL 重新写入")
        void update_neverExpiringKeyStaysPermanent() {
            when(stringRedisTemplate.getExpire("forever")).thenReturn(-1L);
            when(stringRedisTemplate.opsForValue()).thenReturn(stringOps);

            dao.update("forever", "new");

            verify(stringOps).set("forever", "new");
        }

        @Test
        @DisplayName("设置为永不过期且当前有 TTL 时，读取原值后不带 TTL 重写")
        void updateTimeout_toNeverExpire_rewritesWithoutTtl() {
            when(stringRedisTemplate.getExpire("k")).thenReturn(30L);
            when(stringRedisTemplate.opsForValue()).thenReturn(stringOps);
            when(stringOps.get("k")).thenReturn("value");

            dao.updateTimeout("k", SaTokenDao.NEVER_EXPIRE);

            verify(stringOps).set("k", "value");
        }

        @Test
        @DisplayName("设置为永不过期但当前已永不过期时不做任何写入")
        void updateTimeout_alreadyNeverExpire_doesNothing() {
            when(stringRedisTemplate.getExpire("k")).thenReturn(-1L);

            dao.updateTimeout("k", SaTokenDao.NEVER_EXPIRE);

            verify(stringRedisTemplate, never()).opsForValue();
            verify(stringRedisTemplate, never()).expire(any(), any(Long.class), any());
        }

        @Test
        @DisplayName("设置有限超时直接更新过期时间，不重写值")
        void updateTimeout_finite_setsExpire() {
            dao.updateTimeout("k", 45);

            verify(stringRedisTemplate).expire("k", 45L, TimeUnit.SECONDS);
            verify(stringRedisTemplate, never()).opsForValue();
        }

        @Test
        @DisplayName("按前缀和关键字匹配键并分页")
        void searchData_buildsPatternAndPages() {
            Set<String> keys = new LinkedHashSet<>(List.of("satoken:login:a1", "satoken:login:a2", "satoken:login:a3"));
            when(stringRedisTemplate.keys("satoken:login:*a*")).thenReturn(keys);

            List<String> page = dao.searchData("satoken:login:", "a", 1, 2, true);

            assertEquals(List.of("satoken:login:a2", "satoken:login:a3"), page);
        }

    }

    @Nested
    @DisplayName("对象读写")
    class ObjectValues {

        @ParameterizedTest
        @ValueSource(longs = {0, -2, -10})
        @DisplayName("超时为 0 或小于等于 -2 时不写入")
        void setObject_nonWritableTimeout_skipsWrite(long timeout) {
            dao.setObject("k", new Object(), timeout);

            verifyNoInteractions(objectRedisTemplate);
        }

        @Test
        @DisplayName("永不过期时不带 TTL 写入，否则按秒设置 TTL")
        void setObject_neverExpireVersusTtl() {
            when(objectRedisTemplate.opsForValue()).thenReturn(objectOps);
            Object first = new Object();
            Object second = new Object();

            dao.setObject("k1", first, SaTokenDao.NEVER_EXPIRE);
            dao.setObject("k2", second, 90);

            verify(objectOps).set("k1", first);
            verify(objectOps).set("k2", second, 90L, TimeUnit.SECONDS);
        }

        @Test
        @DisplayName("updateObject 沿用原有 TTL，键不存在时不写入")
        void updateObject_keepsRemainingTtlAndSkipsMissingKey() {
            when(objectRedisTemplate.getExpire("exists")).thenReturn(120L);
            when(objectRedisTemplate.getExpire("missing")).thenReturn(-2L);
            when(objectRedisTemplate.opsForValue()).thenReturn(objectOps);
            Object value = new Object();

            dao.updateObject("exists", value);
            dao.updateObject("missing", value);

            verify(objectOps).set("exists", value, 120L, TimeUnit.SECONDS);
            verifyNoMoreInteractions(objectOps);
        }

        @Test
        @DisplayName("对象设置为永不过期且当前有 TTL 时，读取原对象后不带 TTL 重写")
        void updateObjectTimeout_toNeverExpire_rewritesWithoutTtl() {
            Object value = new Object();
            when(objectRedisTemplate.getExpire("k")).thenReturn(30L);
            when(objectRedisTemplate.opsForValue()).thenReturn(objectOps);
            when(objectOps.get("k")).thenReturn(value);

            dao.updateObjectTimeout("k", SaTokenDao.NEVER_EXPIRE);

            verify(objectOps).set("k", value);
        }

        @Test
        @DisplayName("对象已永不过期时设置永不过期不做任何写入")
        void updateObjectTimeout_alreadyNeverExpire_doesNothing() {
            when(objectRedisTemplate.getExpire("k")).thenReturn(-1L);

            dao.updateObjectTimeout("k", SaTokenDao.NEVER_EXPIRE);

            verify(objectRedisTemplate, never()).opsForValue();
        }

        @Test
        @DisplayName("对象设置有限超时直接更新过期时间")
        void updateObjectTimeout_finite_setsExpire() {
            dao.updateObjectTimeout("k", 45);

            verify(objectRedisTemplate).expire("k", 45L, TimeUnit.SECONDS);
        }

        @Test
        @DisplayName("按类型读取对象：类型匹配返回对象，不匹配或不存在返回 null")
        void getObject_byType() {
            when(objectRedisTemplate.opsForValue()).thenReturn(objectOps);
            when(objectOps.get("s")).thenReturn("text");
            when(objectOps.get("missing")).thenReturn(null);

            assertEquals("text", dao.getObject("s", String.class));
            assertNull(dao.getObject("s", Integer.class));
            assertNull(dao.getObject("missing", String.class));
        }

    }

    @Test
    @DisplayName("删除字符串和对象键分别使用对应的模板")
    void delete_usesMatchingTemplate() {
        dao.delete("s");
        dao.deleteObject("o");

        verify(stringRedisTemplate).delete("s");
        verify(objectRedisTemplate).delete("o");
        verify(stringRedisTemplate, never()).delete("o");
    }

}