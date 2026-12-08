package im.zhaojun.zfile.module.config.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.config.event.SystemConfigChange;
import im.zhaojun.zfile.module.config.mapper.SystemConfigMapper;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.model.entity.SystemConfig;
import im.zhaojun.zfile.module.config.model.enums.GuestHomepageScopeEnum;
import im.zhaojun.zfile.module.config.model.enums.HeaderLayoutEnum;
import im.zhaojun.zfile.module.dns.result.DnsCheckResult;
import im.zhaojun.zfile.module.dns.result.DnsResolveResult;
import im.zhaojun.zfile.module.link.model.enums.RefererTypeEnum;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link SystemConfigLoader} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("SystemConfigLoader 单元测试")
class SystemConfigLoaderTest {

    @Nested
    @DisplayName("loadSystemConfig")
    class LoadSystemConfigTest {

        @Test
        @DisplayName("混合类型配置应正确填充 DTO")
        void loadSystemConfig_mixedFields_fillDto() {
            DnsCheckResult dnsCheckResult = new DnsCheckResult();
            dnsCheckResult.setStatus("success");
            dnsCheckResult.setMessage("系统 DNS 工作正常");

            SystemConfigLoader systemConfigLoader = createSystemConfigLoader(List.of(
                    createSystemConfig(1, "siteName", "ZFile"),
                    createSystemConfig(2, "refererType", "black_list"),
                    createSystemConfig(3, "dnsLastCheckDetails", JsonUtil.toJson(dnsCheckResult)),
                    createSystemConfig(4, "sessionExpireOptions", "[0,60,1440]"),
                    createSystemConfig(5, "unknownField", "unknown"),
                    createSystemConfig(6, "domain", "legacy-domain"),
                    createSystemConfig(7, "enableHoverMenu", "true"),
                    createSystemConfig(8, "folderFirst", "false"),
                    createSystemConfig(9, "guestHomepageScope", "share"),
                    createSystemConfig(10, "proxyTestTargetUrl", "https://example.com/health"),
                    createSystemConfig(11, "newAccessRulesActive", "true")
            ));

            SystemConfigDTO result = systemConfigLoader.loadSystemConfig();

            assertEquals("ZFile", result.getSiteName());
            assertEquals(RefererTypeEnum.BLACK_LIST, result.getRefererType());
            assertNotNull(result.getDnsLastCheckDetails());
            assertEquals("success", result.getDnsLastCheckDetails().getStatus());
            assertEquals("系统 DNS 工作正常", result.getDnsLastCheckDetails().getMessage());
            assertEquals(List.of(0, 60, 1440), result.getSessionExpireOptions());
            assertFalse(result.getFolderFirst());
            assertEquals(GuestHomepageScopeEnum.SHARE, result.getGuestHomepageScope());
            assertEquals("https://example.com/health", result.getProxyTestTargetUrl());
        }

        @Test
        @DisplayName("JSON 坏数据时应跳过当前字段并继续加载")
        void loadSystemConfig_invalidJson_skipCurrentField() {
            SystemConfigLoader systemConfigLoader = createSystemConfigLoader(List.of(
                    createSystemConfig(1, "dnsLastCheckDetails", "{bad-json"),
                    createSystemConfig(2, "siteName", "ZFile")
            ));

            SystemConfigDTO result = assertDoesNotThrow(() -> systemConfigLoader.loadSystemConfig());

            assertEquals("ZFile", result.getSiteName());
            assertNull(result.getDnsLastCheckDetails());
        }

        @Test
        @DisplayName("会话有效期配置解析失败时应报错")
        void loadSystemConfig_invalidSessionOptions_shouldReject() {
            SystemConfigLoader systemConfigLoader = createSystemConfigLoader(List.of(
                    createSystemConfig(1, "sessionExpireOptions", "{bad-json")
            ));

            assertThrows(IllegalStateException.class, systemConfigLoader::loadSystemConfig);
        }

    }

    @Nested
    @DisplayName("loadSystemConfigMap")
    class LoadSystemConfigMapTest {

        @Test
        @DisplayName("重复配置名时应保留后者")
        void loadSystemConfigMap_duplicateName_keepLatestValue() {
            SystemConfig first = createSystemConfig(1, "siteName", "旧站点名");
            SystemConfig second = createSystemConfig(2, "siteName", "新站点名");

            SystemConfigLoader systemConfigLoader = createSystemConfigLoader(List.of(first, second));

            Map<String, SystemConfig> result = systemConfigLoader.loadSystemConfigMap();

            assertEquals(1, result.size());
            assertSame(second, result.get("siteName"));
        }

    }

    @Nested
    @DisplayName("buildChanges")
    class BuildChangesTest {

        @ParameterizedTest
        @EnumSource(HeaderLayoutEnum.class)
        @DisplayName("页头布局保存为取值字符串，重新加载后得到同一枚举")
        void headerLayout_savedAndReloaded_shouldKeepLayout(HeaderLayoutEnum layout) {
            SystemConfig stored = createSystemConfig(1, "headerLayout",
                    layout == HeaderLayoutEnum.DUAL ? "single" : "dual");
            SystemConfigDTO update = new SystemConfigDTO();
            update.setHeaderLayout(layout);

            List<SystemConfigChange> changes = createSystemConfigLoader(List.of())
                    .buildChanges(update, Map.of("headerLayout", stored));

            assertEquals(1, changes.size());
            SystemConfig saved = changes.getFirst().newSystemConfig();
            assertEquals(layout.getValue(), saved.getValue());
            assertEquals(layout, createSystemConfigLoader(List.of(saved)).loadSystemConfig().getHeaderLayout());
        }

        @Test
        @DisplayName("相同值不应生成变更")
        void buildChanges_sameValue_skip() {
            SystemConfigLoader systemConfigLoader = createSystemConfigLoader(List.of());
            SystemConfigDTO systemConfigDTO = new SystemConfigDTO();
            systemConfigDTO.setSiteName("站点名称");

            Map<String, SystemConfig> systemConfigMapInDb = Map.of(
                    "siteName", createSystemConfig(1, "siteName", "站点名称")
            );

            List<SystemConfigChange> changes = systemConfigLoader.buildChanges(systemConfigDTO, systemConfigMapInDb);

            assertTrue(changes.isEmpty());
        }

        @Test
        @DisplayName("枚举和 JSON 字段变更应正确序列化")
        void buildChanges_enumAndJsonField_generateChanges() {
            SystemConfigLoader systemConfigLoader = createSystemConfigLoader(List.of());
            SystemConfigDTO systemConfigDTO = new SystemConfigDTO();
            systemConfigDTO.setRefererType(RefererTypeEnum.WHITE_LIST);
            systemConfigDTO.setSessionExpireOptions(List.of(0, 60, 1440));
            systemConfigDTO.setFolderFirst(Boolean.FALSE);
            systemConfigDTO.setGuestHomepageScope(GuestHomepageScopeEnum.FILE_HOME);

            Map<String, SystemConfig> systemConfigMapInDb = new HashMap<>();
            systemConfigMapInDb.put("refererType", createSystemConfig(1, "refererType", "off"));
            systemConfigMapInDb.put("sessionExpireOptions", createSystemConfig(2, "sessionExpireOptions", "[1]"));
            systemConfigMapInDb.put("folderFirst", createSystemConfig(3, "folderFirst", "true"));
            systemConfigMapInDb.put("guestHomepageScope", createSystemConfig(4, "guestHomepageScope", "all"));

            List<SystemConfigChange> changes = systemConfigLoader.buildChanges(systemConfigDTO, systemConfigMapInDb);

            assertEquals(4, changes.size());

            Map<String, String> changeMap = new HashMap<>();
            for (SystemConfigChange change : changes) {
                changeMap.put(change.newSystemConfig().getName(), change.newSystemConfig().getValue());
            }

            assertEquals("white_list", changeMap.get("refererType"));
            assertEquals("[0,60,1440]", changeMap.get("sessionExpireOptions"));
            assertEquals("false", changeMap.get("folderFirst"));
            assertEquals("fileHome", changeMap.get("guestHomepageScope"));
        }

        @Test
        @DisplayName("空字段按局部更新语义应忽略")
        void buildChanges_nullField_skipAsPartialUpdate() {
            SystemConfigLoader systemConfigLoader = createSystemConfigLoader(List.of());
            SystemConfigDTO systemConfigDTO = new SystemConfigDTO();

            Map<String, SystemConfig> systemConfigMapInDb = Map.of(
                    "siteName", createSystemConfig(1, "siteName", "站点名称")
            );

            List<SystemConfigChange> changes = systemConfigLoader.buildChanges(systemConfigDTO, systemConfigMapInDb);

            assertTrue(changes.isEmpty());
        }

        @Test
        @DisplayName("数据库残留已删除字段不影响当前字段更新")
        void buildChanges_legacyDbField_shouldIgnore() {
            SystemConfigLoader systemConfigLoader = createSystemConfigLoader(List.of());
            SystemConfigDTO systemConfigDTO = new SystemConfigDTO();
            systemConfigDTO.setSiteName("新站点名");

            Map<String, SystemConfig> systemConfigMapInDb = Map.of(
                    "siteName", createSystemConfig(1, "siteName", "旧站点名"),
                    "enableHoverMenu", createSystemConfig(2, "enableHoverMenu", "true")
            );

            List<SystemConfigChange> changes = systemConfigLoader.buildChanges(systemConfigDTO, systemConfigMapInDb);

            assertEquals(1, changes.size());
            assertEquals("siteName", changes.getFirst().newSystemConfig().getName());
            assertEquals("新站点名", changes.getFirst().newSystemConfig().getValue());
        }

        @Test
        @DisplayName("待保存字段缺少数据库记录时应直接报错")
        void buildChanges_missingDbField_shouldReject() {
            SystemConfigLoader systemConfigLoader = createSystemConfigLoader(List.of());
            SystemConfigDTO systemConfigDTO = new SystemConfigDTO();
            systemConfigDTO.setSiteName("新站点名");

            SystemException exception = assertThrows(SystemException.class,
                    () -> systemConfigLoader.buildChanges(systemConfigDTO, Map.of(
                            "enableHoverMenu", createSystemConfig(1, "enableHoverMenu", "true"))));

            assertEquals(ErrorCode.SYSTEM_ERROR.getCode(), exception.getCode());
            assertTrue(exception.getMessage().contains("siteName"));
        }

        @Test
        @DisplayName("待保存字段序列化失败时应保留原因并报错")
        @SuppressWarnings({"unchecked", "rawtypes"})
        void buildChanges_serializationFails_shouldReject() {
            SystemConfigLoader systemConfigLoader = createSystemConfigLoader(List.of());
            SystemConfigDTO systemConfigDTO = new SystemConfigDTO();
            DnsCheckResult details = new DnsCheckResult();
            DnsResolveResult resolve = new DnsResolveResult();
            resolve.setIps((List) List.of(new Object()));
            details.setSystemResolve(resolve);
            systemConfigDTO.setDnsLastCheckDetails(details);

            SystemException exception = assertThrows(SystemException.class,
                    () -> systemConfigLoader.buildChanges(systemConfigDTO, Map.of(
                            "dnsLastCheckDetails", createSystemConfig(1, "dnsLastCheckDetails", "{}"))));

            assertEquals(ErrorCode.SYSTEM_ERROR.getCode(), exception.getCode());
            assertTrue(exception.getMessage().contains("dnsLastCheckDetails"));
            assertEquals("JSON 序列化失败", exception.getCause().getMessage());
        }

    }

    private SystemConfigLoader createSystemConfigLoader(List<SystemConfig> systemConfigList) {
        return new SystemConfigLoader(createSystemConfigMapper(systemConfigList));
    }

    private SystemConfigMapper createSystemConfigMapper(List<SystemConfig> systemConfigList) {
        return (SystemConfigMapper) Proxy.newProxyInstance(
                SystemConfigMapper.class.getClassLoader(),
                new Class<?>[]{SystemConfigMapper.class},
                (proxy, method, args) -> {
                    if ("findAll".equals(method.getName())) {
                        return systemConfigList;
                    }
                    throw new UnsupportedOperationException("未实现的方法: " + method.getName());
                });
    }


    private SystemConfig createSystemConfig(Integer id, String name, String value) {
        SystemConfig systemConfig = new SystemConfig();
        systemConfig.setId(id);
        systemConfig.setName(name);
        systemConfig.setValue(value);
        systemConfig.setTitle(name);
        return systemConfig;
    }

}