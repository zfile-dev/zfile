package im.zhaojun.zfile.module.storage.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import im.zhaojun.zfile.core.config.mybatis.MyMetaObjectHandler;
import im.zhaojun.zfile.core.config.spring.SpringCacheConfig;
import im.zhaojun.zfile.core.config.redis.RedisRuntimeMode;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.net.rest.enums.ProxyType;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.storage.constant.StorageConfigConstant;
import im.zhaojun.zfile.module.storage.mapper.NetworkProxyMapper;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceConfigMapper;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceMapper;
import im.zhaojun.zfile.module.storage.model.entity.NetworkProxy;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.request.admin.SaveNetworkProxyRequest;
import im.zhaojun.zfile.module.storage.model.result.NetworkProxyResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 网络出站代理集成测试。
 * <p>
 * 验证 V113 双库迁移后 network_proxy 真实落库读写、save→读回(防"写入读不回")、
 * 删除保护反查、resolveProxyConfig 走库的端到端行为。
 *
 * @author zhaojun
 */
@SpringBootTest(
        classes = NetworkProxyServiceIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@DisplayName("NetworkProxy 集成测试")
class NetworkProxyServiceIntegrationTest {

    private static final Integer TEST_STORAGE_ID = 99997;

    @Autowired
    private NetworkProxyService networkProxyService;

    @Autowired
    private NetworkProxyMapper networkProxyMapper;

    @Autowired
    private StorageSourceConfigMapper storageSourceConfigMapper;

    @Autowired
    private StorageSourceMapper storageSourceMapper;

    @Autowired
    private CacheManager cacheManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private SystemConfigService systemConfigService;

    @MockitoBean
    private AuditLogService auditLogService;

    @MockitoBean
    private RedisRuntimeMode redisRuntimeMode;

    @Test
    @DisplayName("代理测试配置迁移应初始化默认值")
    void proxyTestConfigMigrations_shouldInitializeDefaults() {
        String targetUrl = jdbcTemplate.queryForObject(
                "select value from system_config where name = 'proxyTestTargetUrl'", String.class);
        Integer connectTimeout = jdbcTemplate.queryForObject(
                "select value from system_config where name = 'proxyTestConnectTimeoutSecond'", Integer.class);
        Integer readTimeout = jdbcTemplate.queryForObject(
                "select value from system_config where name = 'proxyTestReadTimeoutSecond'", Integer.class);

        assertEquals(NetworkProxyService.DEFAULT_PROBE_URL, targetUrl);
        assertEquals(5, connectTimeout);
        assertEquals(10, readTimeout);
    }

    @BeforeEach
    void setUp() {
        clearTestData();
    }

    @AfterEach
    void tearDown() {
        clearTestData();
    }

    private SaveNetworkProxyRequest buildRequest() {
        SaveNetworkProxyRequest request = new SaveNetworkProxyRequest();
        request.setName("集成测试代理");
        request.setType("HTTP");
        request.setHost("127.0.0.1");
        request.setPort(7890);
        request.setUsername("test-user");
        request.setPassword("test-password");
        request.setRemark("集成测试备注");
        return request;
    }

    @Nested
    @DisplayName("save 落库与读回")
    class SaveAndReadBackTest {

        @Test
        @DisplayName("新增后所有字段应能完整读回(防写入读不回)")
        void save_create_shouldReadBackAllFields() {
            Integer id = networkProxyService.save(buildRequest());
            assertNotNull(id);

            NetworkProxy saved = networkProxyMapper.selectById(id);
            assertNotNull(saved);
            assertEquals("集成测试代理", saved.getName());
            assertEquals("HTTP", saved.getType());
            assertEquals("127.0.0.1", saved.getHost());
            assertEquals(7890, saved.getPort());
            assertEquals("test-user", saved.getUsername());
            assertEquals("test-password", saved.getPassword());
            assertEquals("集成测试备注", saved.getRemark());
            // create_time 在 insert 时由 MetaObjectHandler 自动填充; update_time 仅在 update 时填充, 新增后为 null(对齐 User 实体约定)
            assertNotNull(saved.getCreateTime());
            assertNull(saved.getUpdateTime());
        }

        @Test
        @DisplayName("列表回显返回密码明文与存储源引用统计")
        void list_shouldReturnPassword() {
            Integer proxyId = networkProxyService.save(buildRequest());

            StorageSource storageSource = new StorageSource();
            storageSource.setId(TEST_STORAGE_ID);
            storageSource.setName("引用代理的 OneDrive");
            storageSource.setKey("it-onedrive-" + TEST_STORAGE_ID);
            storageSource.setType(StorageTypeEnum.ONE_DRIVE);
            storageSource.setEnable(false);
            storageSource.setOrderNum(9999);
            storageSourceMapper.insert(storageSource);

            StorageSourceConfig config = new StorageSourceConfig();
            config.setStorageId(TEST_STORAGE_ID);
            config.setName(StorageConfigConstant.PROXY_ID_KEY);
            config.setValue(String.valueOf(proxyId));
            storageSourceConfigMapper.insert(config);

            List<NetworkProxyResult> results = networkProxyService.list().stream()
                    .filter(r -> "集成测试代理".equals(r.getName()))
                    .toList();

            assertEquals(1, results.size());
            NetworkProxyResult result = results.get(0);
            assertEquals("test-user", result.getUsername());
            assertEquals("test-password", result.getPassword());
            assertEquals("127.0.0.1", result.getHost());
            assertEquals(1, result.getStorageList().size());
            NetworkProxyResult.ReferencedStorage ref = result.getStorageList().get(0);
            assertEquals(TEST_STORAGE_ID, ref.getId());
            assertEquals("引用代理的 OneDrive", ref.getName());
            assertEquals("it-onedrive-" + TEST_STORAGE_ID, ref.getKey());
            assertEquals("onedrive", ref.getType());
            assertEquals("OneDrive", ref.getTypeDescription());
        }

        @Test
        @DisplayName("可空字段(username/password/remark)允许 null 落库与读回")
        void save_nullableFields_shouldPersistNull() {
            SaveNetworkProxyRequest request = buildRequest();
            request.setUsername(null);
            request.setPassword(null);
            request.setRemark(null);

            Integer id = networkProxyService.save(request);
            NetworkProxy saved = networkProxyMapper.selectById(id);

            assertNull(saved.getUsername());
            assertNull(saved.getPassword());
            assertNull(saved.getRemark());
        }

        @Test
        @DisplayName("编辑时清空 username 能真正写回 null")
        void save_update_clearsUsername() {
            Integer id = networkProxyService.save(buildRequest());

            SaveNetworkProxyRequest update = buildRequest();
            update.setId(id);
            update.setUsername(null);
            networkProxyService.save(update);

            NetworkProxy saved = networkProxyMapper.selectById(id);
            assertEquals("test-password", saved.getPassword());
            assertNull(saved.getUsername());
            // 编辑后 update_time 应被自动填充
            assertNotNull(saved.getUpdateTime());
        }

        @Test
        @DisplayName("编辑时清空密码能真正写回 null")
        void save_update_clearPassword_shouldPersistNull() {
            Integer id = networkProxyService.save(buildRequest());

            SaveNetworkProxyRequest update = buildRequest();
            update.setId(id);
            update.setPassword("");
            networkProxyService.save(update);

            NetworkProxy saved = networkProxyMapper.selectById(id);
            assertNull(saved.getPassword());
            assertNotNull(saved.getUpdateTime());
        }

    }

    @Nested
    @DisplayName("resolveProxyConfig 走库")
    class ResolveProxyConfigTest {

        @Test
        @DisplayName("命中代理返回启用的代理配置")
        void resolve_hit_shouldReturnEnabled() {
            Integer id = networkProxyService.save(buildRequest());

            ProxyConfig config = networkProxyService.resolveProxyConfig(id);

            assertTrue(config.isEnabled());
            assertEquals(ProxyType.HTTP, config.getType());
            assertEquals("127.0.0.1", config.getHost());
            assertEquals(7890, config.getPort());
            assertTrue(config.hasCredential());
        }

        @Test
        @DisplayName("proxyId 指向的代理不存在时报告代理不存在")
        void resolve_notFound_shouldReject() {
            BizException ex = assertThrows(BizException.class, () -> networkProxyService.resolveProxyConfig(88888));
            assertEquals(ErrorCode.BIZ_NETWORK_PROXY_NOT_FOUND.getCode(), ex.getCode());
        }

        @Test
        @DisplayName("经门面二次解析命中缓存: 首次落缓存, 绕过失效直删库后仍返回原配置")
        void resolve_twice_shouldHitCache() {
            Integer id = networkProxyService.save(buildRequest());

            // 首次解析: 门面跨 bean 调用 Query.findById, @Cacheable 将实体落入 networkProxy 缓存(key=id)
            ProxyConfig first = networkProxyService.resolveProxyConfig(id);
            assertTrue(first.isEnabled());

            Cache cache = cacheManager.getCache("networkProxy");
            assertNotNull(cache);
            assertNotNull(cache.get(id), "首次解析后代理实体应已落缓存, 证明跨 bean @Cacheable 生效");

            // 绕过 CommandService 的 @CacheEvict 直接删库, 制造库与缓存不一致
            networkProxyMapper.deleteById(id);

            // 二次解析仍返回启用配置 => 命中缓存未再查库(挪门面后跨 bean @Cacheable 命中的判据)
            ProxyConfig second = networkProxyService.resolveProxyConfig(id);
            assertTrue(second.isEnabled());
            assertEquals("127.0.0.1", second.getHost());
            assertEquals(7890, second.getPort());
        }

    }

    @Nested
    @DisplayName("delete 删除保护")
    class DeleteProtectionTest {

        @Test
        @DisplayName("被存储源引用时拒绝删除并提示引用存储源名称")
        void delete_referenced_shouldThrowAndKeepRecord() {
            Integer proxyId = networkProxyService.save(buildRequest());

            // 构造一个引用该代理的存储源 + EAV 引用行
            StorageSource storageSource = new StorageSource();
            storageSource.setId(TEST_STORAGE_ID);
            storageSource.setName("引用代理的 OneDrive");
            storageSource.setKey("it-onedrive-" + TEST_STORAGE_ID);
            storageSource.setType(StorageTypeEnum.ONE_DRIVE);
            storageSource.setEnable(false);
            storageSource.setOrderNum(9999);
            storageSourceMapper.insert(storageSource);

            StorageSourceConfig config = new StorageSourceConfig();
            config.setStorageId(TEST_STORAGE_ID);
            config.setName(StorageConfigConstant.PROXY_ID_KEY);
            config.setValue(String.valueOf(proxyId));
            storageSourceConfigMapper.insert(config);

            BizException ex = assertThrows(BizException.class, () -> networkProxyService.delete(proxyId));
            assertEquals(ErrorCode.BIZ_NETWORK_PROXY_IN_USE.getCode(), ex.getCode());
            assertTrue(ex.getMessage().contains("引用代理的 OneDrive"));

            // 删除被拒后记录仍在
            assertNotNull(networkProxyMapper.selectById(proxyId));
        }

        @Test
        @DisplayName("未被引用时正常删除")
        void delete_notReferenced_shouldRemove() {
            Integer proxyId = networkProxyService.save(buildRequest());

            networkProxyService.delete(proxyId);

            assertNull(networkProxyMapper.selectById(proxyId));
        }

    }

    private void clearTestData() {
        // 清理本测试可能写入的存储源引用行与存储源
        storageSourceConfigMapper.delete(Wrappers.<StorageSourceConfig>lambdaQuery()
                .eq(StorageSourceConfig::getStorageId, TEST_STORAGE_ID));
        storageSourceMapper.deleteById(TEST_STORAGE_ID);
        // 清理本测试写入的代理(按名称, 避免误删其他数据)
        networkProxyMapper.delete(Wrappers.<NetworkProxy>lambdaQuery()
                .eq(NetworkProxy::getName, "集成测试代理"));

        Cache cache = cacheManager.getCache("networkProxy");
        if (cache != null) {
            cache.clear();
        }
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan("im.zhaojun.zfile.module.storage.mapper")
    @Import({
            DataSourceBeanPostProcessor.class,
            MyMetaObjectHandler.class,
            SpringCacheConfig.class,
            NetworkProxyService.class,
            NetworkProxyQueryService.class,
            NetworkProxyCommandService.class,
            StorageProxyTestService.class
    })
    static class TestApplication {
    }

}