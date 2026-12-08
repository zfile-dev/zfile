package im.zhaojun.zfile.module.config.event;

import im.zhaojun.zfile.core.config.spring.SpringCacheConfig;
import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import im.zhaojun.zfile.core.config.redis.RedisRuntimeMode;
import im.zhaojun.zfile.module.config.mapper.SystemConfigMapper;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.model.entity.SystemConfig;
import im.zhaojun.zfile.module.config.controller.SettingController;
import im.zhaojun.zfile.module.config.convert.SystemConfigConvert;
import im.zhaojun.zfile.module.config.model.request.UpdateAccessPageRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateAccessSettingRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateGuestConfigRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateLinkSettingRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateSecurityPageRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateSecuritySettingRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateSessionConfigRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateViewSettingRequest;
import im.zhaojun.zfile.module.config.service.AdminConfigValidationService;
import im.zhaojun.zfile.module.config.service.DefaultSiteConfigCustomizer;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.service.SystemConfigCommandService;
import im.zhaojun.zfile.module.config.service.SystemConfigLoader;
import im.zhaojun.zfile.module.config.service.SystemConfigQueryService;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.user.service.login.TurnstileVerifyService;
import org.mybatis.spring.annotation.MapperScan;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.mapstruct.factory.Mappers;

import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link SystemConfigService} 提交后语义集成测试。
 *
 * @author zhaojun
 */
@SpringBootTest(
        classes = SystemConfigAfterCommitIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@RecordApplicationEvents
@DisplayName("SystemConfig 提交后语义集成测试")
class SystemConfigAfterCommitIntegrationTest {

    private static final String SITE_NAME_KEY = "siteName";

    @Autowired
    private SystemConfigService systemConfigService;

    @Autowired
    private SystemConfigMapper systemConfigMapper;

    @Autowired
    private CacheManager cacheManager;

    @Autowired
    private PlatformTransactionManager platformTransactionManager;

    @Autowired
    private ApplicationEvents applicationEvents;

    @Autowired
    private SiteNameRuntimeProbe siteNameRuntimeProbe;

    @MockitoBean
    private AuditLogService auditLogService;

    private TransactionTemplate transactionTemplate;

    private String originalSiteName;

    @BeforeEach
    void setUp() {
        transactionTemplate = new TransactionTemplate(platformTransactionManager);
        originalSiteName = getSiteNameInDb();
        clearSystemConfigCache();
        siteNameRuntimeProbe.reset();
    }

    @AfterEach
    void tearDown() {
        restoreSiteName();
        clearSystemConfigCache();
        siteNameRuntimeProbe.reset();
    }

    @Nested
    @DisplayName("updateSystemConfig")
    class UpdateSystemConfigTest {

        @Test
        @DisplayName("提交后应发布带最新配置的变更事件并刷新缓存")
        void updateSystemConfig_commit_shouldPublishChangedEventWithLatestConfig() {
            SystemConfigDTO cachedBeforeCommit = systemConfigService.getSystemConfig();
            String newSiteName = "提交后站点名称";

            updateSiteName(newSiteName, false);

            List<SystemConfigChangedEvent> changedEvents = applicationEvents.stream(SystemConfigChangedEvent.class).toList();
            assertEquals(1, changedEvents.size());
            assertEquals(newSiteName, changedEvents.getFirst().getSystemConfigDTO().getSiteName());

            SystemConfigDTO cachedAfterCommit = systemConfigService.getSystemConfig();
            assertNotSame(cachedBeforeCommit, cachedAfterCommit);
            assertEquals(newSiteName, cachedAfterCommit.getSiteName());
        }

        @Test
        @DisplayName("回滚后不应发布变更事件且缓存保持原值")
        void updateSystemConfig_rollback_shouldNotPublishChangedEvent() {
            SystemConfigDTO cachedBeforeRollback = systemConfigService.getSystemConfig();

            updateSiteName("回滚站点名称", true);

            assertTrue(applicationEvents.stream(SystemConfigChangedEvent.class).toList().isEmpty());

            SystemConfigDTO cachedAfterRollback = systemConfigService.getSystemConfig();
            assertSame(cachedBeforeRollback, cachedAfterRollback);
            assertEquals(originalSiteName, cachedAfterRollback.getSiteName());
        }

        @Test
        @DisplayName("提交后应执行运行时处理链")
        void updateSystemConfig_commit_shouldRefreshRuntimeMappingsAfterCommit() {
            String newSiteName = "运行时刷新站点名称";

            updateSiteName(newSiteName, false);

            assertEquals(1, siteNameRuntimeProbe.getInvocationCount());
            assertEquals(List.of(newSiteName), siteNameRuntimeProbe.getObservedDbValues());
        }

        @Test
        @DisplayName("回滚后不应执行运行时处理链")
        void updateSystemConfig_rollback_shouldNotRefreshRuntimeMappings() {
            updateSiteName("回滚不刷新站点名称", true);

            assertEquals(0, siteNameRuntimeProbe.getInvocationCount());
            assertTrue(siteNameRuntimeProbe.getObservedDbValues().isEmpty());
        }

    }

    @Nested
    @DisplayName("自定义页面代码持久化")
    class CustomCodeTest {

        private final List<String> codeKeys = List.of(
                "customCss", "customJs", "loginCustomCss", "loginCustomJs", "adminCustomCss", "adminCustomJs");

        private final Map<String, String> originalValues = new LinkedHashMap<>();

        @BeforeEach
        void rememberOriginalValues() {
            for (String key : codeKeys) {
                originalValues.put(key, systemConfigMapper.findByName(key).getValue());
            }
        }

        @AfterEach
        void restoreOriginalValues() {
            originalValues.forEach((key, value) -> {
                SystemConfig config = systemConfigMapper.findByName(key);
                config.setValue(value);
                systemConfigMapper.updateById(config);
            });
            clearSystemConfigCache();
        }

        @Test
        @DisplayName("自定义代码提交后应持久化并刷新配置缓存")
        void updateSystemConfig_customCode_shouldPersistAndInvalidateCache() {
            SystemConfigDTO before = systemConfigService.getSystemConfig();
            SystemConfigDTO update = customCodeUpdate();

            systemConfigService.updateSystemConfig(update);

            SystemConfigDTO after = systemConfigService.getSystemConfig();
            assertNotSame(before, after);
            assertEquals(update.getLoginCustomCss(), after.getLoginCustomCss());
            assertEquals(update.getLoginCustomJs(), after.getLoginCustomJs());
            assertEquals(update.getAdminCustomCss(), after.getAdminCustomCss());
            assertEquals(update.getAdminCustomJs(), after.getAdminCustomJs());
            assertEquals(update.getAdminCustomJs(), systemConfigMapper.findByName("adminCustomJs").getValue());
            assertEquals(originalValues.get("customCss"), after.getCustomCss());
            assertEquals(originalValues.get("customJs"), after.getCustomJs());
        }

        @Test
        @DisplayName("清空指定页面代码时应保留未传入的其他页面代码")
        void updateSystemConfig_clearCode_shouldPreserveOtherScopes() {
            SystemConfigDTO initial = customCodeUpdate();
            systemConfigService.updateSystemConfig(initial);
            SystemConfigDTO update = new SystemConfigDTO();
            update.setLoginCustomCss("");
            update.setAdminCustomJs("");

            systemConfigService.updateSystemConfig(update);

            SystemConfigDTO result = systemConfigService.getSystemConfig();
            assertEquals("", result.getLoginCustomCss());
            assertEquals("", result.getAdminCustomJs());
            assertEquals("", systemConfigMapper.findByName("loginCustomCss").getValue());
            assertEquals("", systemConfigMapper.findByName("adminCustomJs").getValue());
            assertEquals(initial.getLoginCustomJs(), result.getLoginCustomJs());
            assertEquals(initial.getAdminCustomCss(), result.getAdminCustomCss());
            assertEquals(originalValues.get("customCss"), result.getCustomCss());
            assertEquals(originalValues.get("customJs"), result.getCustomJs());
        }

        @Test
        @DisplayName("自定义代码回滚后数据库及缓存应保持原值")
        void updateSystemConfig_customCodeRollback_shouldKeepOriginalValues() {
            SystemConfigDTO before = systemConfigService.getSystemConfig();

            transactionTemplate.executeWithoutResult(status -> {
                systemConfigService.updateSystemConfig(customCodeUpdate());
                status.setRollbackOnly();
            });

            assertSame(before, systemConfigService.getSystemConfig());
            originalValues.forEach((key, value) ->
                    assertEquals(value, systemConfigMapper.findByName(key).getValue(), key));
            assertTrue(applicationEvents.stream(SystemConfigChangedEvent.class).toList().isEmpty());
        }

        private SystemConfigDTO customCodeUpdate() {
            SystemConfigDTO update = new SystemConfigDTO();
            update.setLoginCustomCss(".zf-auth-login::before { content: '欢迎'; }\n");
            update.setLoginCustomJs("<script type=\"module\">window.loginReady = true;</script>");
            update.setAdminCustomCss(".zf-admin-layout { color: green; }");
            update.setAdminCustomJs("window.adminReady = true;\n");
            return update;
        }

    }

    @Nested
    @DisplayName("整页保存与局部配置契约")
    class PageSaveTest {

        private final Map<String, String> originalValues = new LinkedHashMap<>();

        private SettingController controller;

        @BeforeEach
        void prepareController() {
            for (String key : List.of("passwordMinLength", "sessionExpireOptions", "sessionExpireDefault",
                    "guestHomepageTitle", "customClientIpHeaders", "trustedProxyCidrs", "accessIpBlocklist",
                    "recordPreviewLog", "directLinkPrefix")) {
                originalValues.put(key, systemConfigMapper.findByName(key).getValue());
            }
            AdminConfigValidationService validationService = new AdminConfigValidationService(
                    org.mockito.Mockito.mock(StorageSourceService.class), new TurnstileVerifyService());
            controller = new SettingController(systemConfigService, Mappers.getMapper(SystemConfigConvert.class),
                    validationService, new DefaultSiteConfigCustomizer(), new MockHttpServletRequest());
        }

        @AfterEach
        void restoreConfig() {
            originalValues.forEach((key, value) -> {
                SystemConfig config = systemConfigMapper.findByName(key);
                config.setValue(value);
                systemConfigMapper.updateById(config);
            });
            clearSystemConfigCache();
        }

        @Test
        @DisplayName("显示设置保存收藏后两处入口读取同一状态，省略收藏字段的更新保留其值")
        void viewSettingsShareFavoriteStateWithSiteSettings() {
            originalValues.put("favoriteEnabled", systemConfigMapper.findByName("favoriteEnabled").getValue());
            boolean enabled = !Boolean.parseBoolean(originalValues.get("favoriteEnabled"));
            UpdateViewSettingRequest request = new UpdateViewSettingRequest();
            request.setFavoriteEnabled(enabled);
            controller.updateViewSetting(request);

            controller.updateViewSetting(new UpdateViewSettingRequest());

            assertEquals(enabled, controller.getSiteConfig().getData().getFavoriteEnabled());
            assertEquals(enabled, controller.getViewConfig().getData().getFavoriteEnabled());
        }

        @Test
        @DisplayName("安全与会话设置一次提交并刷新两组读取结果")
        void updateSecurityPage_valid_shouldCommitBothGroups() {
            SystemConfigDTO before = systemConfigService.getSystemConfig();

            controller.updateSecurityPage(securityRequest());

            assertEquals(11, controller.getSecurityConfig().getData().getPasswordMinLength());
            assertEquals(List.of(0, 60, -1), controller.getSessionConfig().getData().getSessionExpireOptions());
            assertEquals(60, controller.getSessionConfig().getData().getSessionExpireDefault());
            assertNotSame(before, systemConfigService.getSystemConfig());
            assertEquals(1, applicationEvents.stream(SystemConfigChangedEvent.class).count());
        }

        @Test
        @DisplayName("会话校验失败不写入安全设置")
        void updateSecurityPage_invalidSession_shouldPreserveBothGroups() {
            UpdateSecurityPageRequest request = securityRequest();
            request.getSession().setSessionExpireDefault(1440);

            assertThrows(BizException.class, () -> controller.updateSecurityPage(request));

            assertOriginalValues();
            assertTrue(applicationEvents.stream(SystemConfigChangedEvent.class).toList().isEmpty());
        }

        @Test
        @DisplayName("整页事务回滚时两组设置均不生效")
        void updateSecurityPage_rollback_shouldPreserveBothGroupsAndCache() {
            SystemConfigDTO before = systemConfigService.getSystemConfig();

            transactionTemplate.executeWithoutResult(status -> {
                controller.updateSecurityPage(securityRequest());
                status.setRollbackOnly();
            });

            assertOriginalValues();
            assertSame(before, systemConfigService.getSystemConfig());
            assertTrue(applicationEvents.stream(SystemConfigChangedEvent.class).toList().isEmpty());
        }

        @Test
        @DisplayName("访问规则校验失败不写入访客配置")
        void updateAccessPage_invalidAccess_shouldPreserveGuest() {
            UpdateAccessPageRequest request = accessRequest();
            request.getAccess().setAccessIpBlocklist("300.1.1.1");

            assertThrows(BizException.class, () -> controller.updateAccessPage(request));

            assertOriginalValues();
        }

        @Test
        @DisplayName("访客与访问设置一次提交并回显规范化配置")
        void updateAccessPage_valid_shouldCommitBothGroups() {
            controller.updateAccessPage(accessRequest());

            assertEquals("访客测试首页", controller.getGuestConfig().getData().getGuestHomepageTitle());
            assertEquals("X-Forwarded-For", controller.getAccessConfig().getData().getCustomClientIpHeaders());
            assertEquals(1, applicationEvents.stream(SystemConfigChangedEvent.class).count());
        }

        @Test
        @DisplayName("日志开关更新持久化可重读且不覆盖其他配置")
        void updateLinkSetting_logSwitch_shouldPersistOnlySubmittedFields() {
            UpdateLinkSettingRequest logs = new UpdateLinkSettingRequest();
            logs.setRecordPreviewLog(true);
            controller.updateLinkSetting(logs);
            clearSystemConfigCache();

            var result = controller.getLinkConfig().getData();
            assertTrue(result.getRecordPreviewLog());
            assertEquals(originalValues.get("directLinkPrefix"), result.getDirectLinkPrefix());
            assertEquals("true", systemConfigMapper.findByName("recordPreviewLog").getValue());
        }

        private UpdateSecurityPageRequest securityRequest() {
            UpdateSecuritySettingRequest security = new UpdateSecuritySettingRequest();
            security.setPasswordMinLength(11);
            UpdateSessionConfigRequest session = new UpdateSessionConfigRequest();
            session.setSessionExpireOptions(List.of(0, 60, -1));
            session.setSessionExpireDefault(60);
            UpdateSecurityPageRequest request = new UpdateSecurityPageRequest();
            request.setSecurity(security);
            request.setSession(session);
            return request;
        }

        private UpdateAccessPageRequest accessRequest() {
            UpdateGuestConfigRequest guest = new UpdateGuestConfigRequest();
            guest.setGuestHomepageTitle("访客测试首页");
            UpdateAccessSettingRequest access = new UpdateAccessSettingRequest();
            access.setCustomClientIpHeaders(" X-Forwarded-For \nX-Forwarded-For");
            access.setTrustedProxyCidrs("");
            UpdateAccessPageRequest request = new UpdateAccessPageRequest();
            request.setGuest(guest);
            request.setAccess(access);
            return request;
        }

        private void assertOriginalValues() {
            originalValues.forEach((key, value) ->
                    assertEquals(value, systemConfigMapper.findByName(key).getValue(), key));
        }

    }

    private void updateSiteName(String siteName, boolean rollbackOnly) {
        SystemConfigDTO systemConfigDTO = new SystemConfigDTO();
        systemConfigDTO.setSiteName(siteName);
        transactionTemplate.executeWithoutResult(status -> {
            systemConfigService.updateSystemConfig(systemConfigDTO);
            if (rollbackOnly) {
                status.setRollbackOnly();
            }
        });
    }

    private String getSiteNameInDb() {
        SystemConfig siteNameConfig = systemConfigMapper.findByName(SITE_NAME_KEY);
        return siteNameConfig == null ? null : siteNameConfig.getValue();
    }

    private void restoreSiteName() {
        SystemConfig siteNameConfig = systemConfigMapper.findByName(SITE_NAME_KEY);
        if (siteNameConfig == null) {
            return;
        }
        siteNameConfig.setValue(originalSiteName);
        systemConfigMapper.updateById(siteNameConfig);
    }

    private void clearSystemConfigCache() {
        Cache cache = cacheManager.getCache(SystemConfigService.CACHE_NAME);
        if (cache != null) {
            cache.clear();
        }
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan("im.zhaojun.zfile.module.config.mapper")
    @Import({
            DataSourceBeanPostProcessor.class,
            SpringCacheConfig.class,
            RedisRuntimeMode.class,
            SystemConfigService.class,
            SystemConfigQueryService.class,
            SystemConfigCommandService.class,
            SystemConfigLoader.class,
            SystemConfigAfterCommitHandler.class,
            SystemConfigRuntimeModifyHandlerChain.class
    })
    static class TestApplication {

        @Bean
        SiteNameRuntimeProbe siteNameRuntimeProbe(SystemConfigMapper systemConfigMapper) {
            return new SiteNameRuntimeProbe(systemConfigMapper);
        }

    }

    static class SiteNameRuntimeProbe implements ISystemConfigRuntimeModifyHandler {

        private final SystemConfigMapper systemConfigMapper;

        private final List<String> observedDbValues = new CopyOnWriteArrayList<>();

        SiteNameRuntimeProbe(SystemConfigMapper systemConfigMapper) {
            this.systemConfigMapper = systemConfigMapper;
        }

        @Override
        public void modify(SystemConfigChange systemConfigChange) {
            SystemConfig latestSiteName = systemConfigMapper.findByName(SITE_NAME_KEY);
            observedDbValues.add(latestSiteName == null ? null : latestSiteName.getValue());
        }

        @Override
        public boolean matches(String name) {
            return SITE_NAME_KEY.equals(name);
        }

        int getInvocationCount() {
            return observedDbValues.size();
        }

        List<String> getObservedDbValues() {
            return List.copyOf(observedDbValues);
        }

        void reset() {
            observedDbValues.clear();
        }

    }

}