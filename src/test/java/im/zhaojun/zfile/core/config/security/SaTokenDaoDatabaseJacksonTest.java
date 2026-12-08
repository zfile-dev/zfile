package im.zhaojun.zfile.core.config.security;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.config.SaTokenConfig;
import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.stp.StpLogic;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import im.zhaojun.zfile.core.config.security.mapper.SaTokenDataMapper;
import im.zhaojun.zfile.core.config.security.model.SaTokenData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 数据库版 Sa-Token DAO 测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("数据库版 Sa-Token DAO")
class SaTokenDaoDatabaseJacksonTest {

    @Mock
    private SaTokenDataMapper saTokenDataMapper;

    private SaTokenDaoDatabaseJackson saTokenDao;

    private SaTokenConfig originalConfig;

    private SaTokenDao originalDao;

    private StpLogic originalStpLogic;

    @BeforeEach
    void setUp() {
        originalConfig = SaManager.getConfig();
        originalDao = SaManager.getSaTokenDao();
        originalStpLogic = StpUtil.getStpLogic();
        saTokenDao = new SaTokenDaoDatabaseJackson(saTokenDataMapper);
        saTokenDao.init();
    }

    // 登录会话测试会替换 Sa-Token 全局静态单例，须还原以免影响同一 JVM 中的其他测试。
    @AfterEach
    void restoreSaTokenGlobals() {
        SaManager.setConfig(originalConfig);
        SaManager.setSaTokenDao(originalDao);
        StpUtil.setStpLogic(originalStpLogic);
    }

    @Nested
    @DisplayName("字符串值")
    class StringValueTest {

        @Test
        @DisplayName("写入新 key 时插入数据库并设置过期时间")
        void set_newKey_shouldInsertWithExpireTime() {
            when(saTokenDataMapper.selectById("token:key")).thenReturn(null);

            saTokenDao.set("token:key", "value", 60);

            ArgumentCaptor<SaTokenData> captor = ArgumentCaptor.forClass(SaTokenData.class);
            verify(saTokenDataMapper).insert(captor.capture());
            SaTokenData data = captor.getValue();
            assertEquals("token:key", data.getKeyName());
            assertEquals("value", data.getValueText());
            assertEquals("STRING", data.getValueType());
            assertTrue(data.getExpireTime() > System.currentTimeMillis());
        }

        @Test
        @DisplayName("读取未过期字符串返回原值")
        void get_notExpired_shouldReturnValue() {
            when(saTokenDataMapper.selectById("token:key")).thenReturn(createData("token:key", "value", "STRING", 60_000));

            String value = saTokenDao.get("token:key");

            assertEquals("value", value);
        }

        @Test
        @DisplayName("读取已过期字符串删除数据并返回空")
        void get_expired_shouldDeleteAndReturnNull() {
            when(saTokenDataMapper.selectById("token:key")).thenReturn(createData("token:key", "value", "STRING", -1_000));

            String value = saTokenDao.get("token:key");

            assertNull(value);
            verify(saTokenDataMapper).deleteById("token:key");
        }

    }

    @Nested
    @DisplayName("本地缓存")
    class LocalCacheTest {

        @Test
        @DisplayName("本地缓存命中时不再查询数据库")
        void get_localCacheHit_shouldNotQueryDatabaseAgain() {
            when(saTokenDataMapper.selectById("token:key")).thenReturn(createData("token:key", "value", "STRING", 60_000));

            assertEquals("value", saTokenDao.get("token:key"));
            clearInvocations(saTokenDataMapper);

            assertEquals("value", saTokenDao.get("token:key"));

            verify(saTokenDataMapper, never()).selectById("token:key");
        }

        @Test
        @DisplayName("本地缓存命中时查询剩余时间不再查询数据库")
        void getTimeout_localCacheHit_shouldNotQueryDatabaseAgain() {
            when(saTokenDataMapper.selectById("token:key")).thenReturn(createData("token:key", "value", "STRING", 60_000));

            assertTrue(saTokenDao.getTimeout("token:key") > 0);
            clearInvocations(saTokenDataMapper);

            assertTrue(saTokenDao.getTimeout("token:key") > 0);

            verify(saTokenDataMapper, never()).selectById("token:key");
        }

    }

    @Nested
    @DisplayName("登录会话")
    class LoginSessionTest {

        @Test
        @DisplayName("真实登录会话写入数据库后可通过 token 取到登录用户")
        void loginSession_shouldResolveLoginIdFromDatabase() {
            Map<String, SaTokenData> rows = new HashMap<>();
            doAnswer(invocation -> {
                SaTokenData data = invocation.getArgument(0);
                rows.put(data.getKeyName(), data);
                return 1;
            }).when(saTokenDataMapper).insert(any(SaTokenData.class));
            doAnswer(invocation -> {
                SaTokenData data = invocation.getArgument(0);
                rows.put(data.getKeyName(), data);
                return 1;
            }).when(saTokenDataMapper).updateById(any(SaTokenData.class));
            when(saTokenDataMapper.selectById(any())).thenAnswer(invocation -> rows.get(invocation.<String>getArgument(0)));
            SaTokenConfig config = new SaTokenConfig()
                    .setTokenName("zfile-token")
                    .setIsReadCookie(false)
                    .setIsPrint(false);
            SaManager.setConfig(config);
            SaManager.setSaTokenDao(saTokenDao);
            StpUtil.setStpLogic(new StpLogic(StpUtil.TYPE).setConfig(config));

            String token = StpUtil.createLoginSession(1);

            assertTrue(rows.keySet().stream().anyMatch(key -> key.contains(token)));
            saTokenDao.destroy();
            saTokenDao.init();
            clearInvocations(saTokenDataMapper);
            assertEquals("1", StpUtil.getLoginIdByToken(token));
            verify(saTokenDataMapper, atLeastOnce()).selectById(contains(token));
        }

    }

    @Nested
    @DisplayName("对象值")
    class ObjectValueTest {

        @Test
        @DisplayName("Session 对象写入后可反序列化读取")
        void setObject_session_shouldRoundTrip() {
            when(saTokenDataMapper.selectById("obj:key")).thenReturn(null);
            SaSessionForJacksonCustomized session = new SaSessionForJacksonCustomized("session-id");
            session.setLoginId(1);

            saTokenDao.setObject("obj:key", session, 60);

            ArgumentCaptor<SaTokenData> captor = ArgumentCaptor.forClass(SaTokenData.class);
            verify(saTokenDataMapper).insert(captor.capture());
            assertEquals("obj:key", captor.getValue().getKeyName());
            assertEquals("OBJECT", captor.getValue().getValueType());

            Object value = saTokenDao.getObject("obj:key");

            SaSessionForJacksonCustomized result = assertInstanceOf(SaSessionForJacksonCustomized.class, value);
            assertEquals("session-id", result.getId());
            assertEquals(1, result.getLoginId());
        }

    }

    @Nested
    @DisplayName("过期时间")
    class TimeoutTest {

        @Test
        @DisplayName("永不过期返回 Sa-Token 永不过期常量")
        void getTimeout_neverExpire_shouldReturnNeverExpire() {
            when(saTokenDataMapper.selectById("token:key")).thenReturn(createData("token:key", "value", "STRING", SaTokenDao.NEVER_EXPIRE));

            long timeout = saTokenDao.getTimeout("token:key");

            assertEquals(SaTokenDao.NEVER_EXPIRE, timeout);
        }

        @Test
        @DisplayName("设置非正超时时间会删除 key")
        void updateTimeout_zero_shouldDelete() {
            when(saTokenDataMapper.selectById("token:key"))
                    .thenReturn(createData("token:key", "value", "STRING", 60_000), null);

            saTokenDao.updateTimeout("token:key", 0);

            verify(saTokenDataMapper).deleteById("token:key");
            assertNull(saTokenDao.get("token:key"));
        }

    }

    @Nested
    @DisplayName("搜索与清理")
    class SearchAndCleanTest {

        @Test
        @DisplayName("搜索只返回未过期 key")
        void searchData_shouldSkipExpiredData() {
            when(saTokenDataMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(
                    createData("satoken:login:1", "1", "STRING", 60_000),
                    createData("satoken:login:2", "2", "STRING", -1_000)
            ));

            List<String> keys = saTokenDao.searchData("satoken:", "login", 0, 10, true);

            assertEquals(List.of("satoken:login:1"), keys);
            verify(saTokenDataMapper).deleteById("satoken:login:2");
        }

        @Test
        @DisplayName("搜索反序排序时支持 Sa-Token 修改结果列表")
        void searchData_reverseSort_shouldUseMutableKeyList() {
            when(saTokenDataMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(
                    createData("satoken:login:1", "1", "STRING", 60_000),
                    createData("satoken:login:2", "2", "STRING", 60_000)
            ));

            List<String> keys = saTokenDao.searchData("satoken:", "login", 0, 10, false);

            assertEquals(List.of("satoken:login:2", "satoken:login:1"), keys);
        }

    }

    private SaTokenData createData(String key, String value, String valueType, long expireAfterMillis) {
        SaTokenData data = new SaTokenData();
        data.setKeyName(key);
        data.setValueText(value);
        data.setValueType(valueType);
        if (expireAfterMillis == SaTokenDao.NEVER_EXPIRE) {
            data.setExpireTime(SaTokenDao.NEVER_EXPIRE);
        } else {
            data.setExpireTime(System.currentTimeMillis() + expireAfterMillis);
        }
        return data;
    }

}