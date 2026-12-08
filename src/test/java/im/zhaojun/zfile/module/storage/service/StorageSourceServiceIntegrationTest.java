package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.config.redis.RedisRuntimeMode;
import im.zhaojun.zfile.module.storage.cache.ZFileCacheManager;
import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import im.zhaojun.zfile.core.config.spring.SpringCacheConfig;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.password.service.PasswordConfigService;
import im.zhaojun.zfile.module.readme.service.ReadmeConfigService;
import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.context.StorageSourceContext;
import im.zhaojun.zfile.module.storage.convert.StorageSourceConvert;
import im.zhaojun.zfile.module.storage.event.StorageSourceDeleteEvent;
import im.zhaojun.zfile.module.storage.extension.StorageParamDefCustomizer;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceConfigMapper;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceMapper;
import im.zhaojun.zfile.module.storage.model.bo.InitializationInfoBO;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceAllParamDTO;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.enums.GalleryModeEnum;
import im.zhaojun.zfile.module.storage.model.enums.SearchModeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.IStorageParam;
import im.zhaojun.zfile.module.storage.model.request.base.SaveStorageSourceRequest;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.model.result.SaveStorageSourceResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import im.zhaojun.zfile.module.user.service.UserStorageRootPathResolver;
import im.zhaojun.zfile.module.user.service.UserQueryService;
import im.zhaojun.zfile.testutil.StorageSourceContextTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Scope;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.storage.model.request.admin.CopyStorageSourceRequest;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link StorageSourceService} 集成测试。
 *
 * @author zhaojun
 */
@SpringBootTest(
        classes = StorageSourceServiceIntegrationTest.TestApplication.class,
        webEnvironment = WebEnvironment.NONE)
@ActiveProfiles("test")
@RecordApplicationEvents
@DisplayName("StorageSourceService 集成测试")
class StorageSourceServiceIntegrationTest {

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan({
            "im.zhaojun.zfile.module.storage.mapper"
    })
    @Import({
            DataSourceBeanPostProcessor.class,
            SpringCacheConfig.class,
            RedisRuntimeMode.class,
            StorageSourceService.class,
            StorageSourceQueryService.class,
            StorageSourcePersistenceService.class,
            StorageSourceTransactionService.class,
            StorageSourceLicensePolicy.Default.class,
            StorageSourceConfigService.class,
            StorageSourceConfigQueryService.class,
            StorageSourceConfigCommandService.class,
            UserStorageRootPathResolver.class
    })
    static class TestApplication {

        @Bean
        StorageSourceConvert storageSourceConvert() {
            return new StorageSourceConvert() {
                @Override
                public java.util.List<im.zhaojun.zfile.module.storage.model.result.StorageSourceResult> entityToResultList(java.util.List<StorageSource> list) {
                    return List.of();
                }

                @Override
                public im.zhaojun.zfile.module.storage.model.result.StorageSourceConfigResult entityToConfigResult(StorageSource storageSource, im.zhaojun.zfile.module.readme.model.ResolvedReadme readme) {
                    return new im.zhaojun.zfile.module.storage.model.result.StorageSourceConfigResult();
                }

                @Override
                public java.util.List<im.zhaojun.zfile.module.storage.model.result.StorageSourceAdminResult> entityToAdminResultList(java.util.List<StorageSource> list) {
                    return List.of();
                }

                @Override
                public im.zhaojun.zfile.module.storage.model.dto.StorageSourceDTO entityToDTO(StorageSource storageSource, StorageSourceAllParamDTO storageSourceAllParam) {
                    return null;
                }

                @Override
                public StorageSource saveRequestToEntity(SaveStorageSourceRequest request) {
                    StorageSource storageSource = new StorageSource();
                    storageSource.setId(request.getId());
                    storageSource.setName(request.getName());
                    storageSource.setKey(request.getKey());
                    storageSource.setRemark(request.getRemark());
                    storageSource.setType(request.getType());
                    storageSource.setEnable(request.getEnable());
                    storageSource.setSearchEnable(request.isSearchEnable());
                    storageSource.setSearchMode(request.getSearchMode());
                    storageSource.setOrderNum(request.getOrderNum());
                    storageSource.setGalleryMode(request.getGalleryMode());
                    storageSource.setGalleryAutoRatio(request.getGalleryAutoRatio());
                    storageSource.setGalleryAutoMinImageCount(request.getGalleryAutoMinImageCount());
                    storageSource.setCompatibilityReadme(request.isCompatibilityReadme());
                    return storageSource;
                }
            };
        }

        @Bean
        @Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
        StubStorageFileService stubStorageFileService() {
            return new StubStorageFileService();
        }

    }

    @MockitoBean
    private StorageParamDefCustomizer storageParamDefCustomizer;

    @MockitoBean
    private UserStorageSourceService userStorageSourceService;

    @MockitoBean
    private UserQueryService userQueryService;

    @MockitoBean
    private PasswordConfigService passwordConfigService;

    @MockitoBean
    private ReadmeConfigService readmeConfigService;

    @MockitoBean
    private ZFileCacheManager zfileCacheManager;

    @MockitoBean
    private AuditLogService auditLogService;

    @MockitoBean
    private SystemConfigService systemConfigService;

    @MockitoBean
    private StorageSourceAuditRecorder storageSourceAuditRecorder;

    @Autowired
    private StorageSourceService storageSourceService;

    @Autowired
    private StorageSourceMapper storageSourceMapper;

    @Autowired
    private StorageSourceConfigMapper storageSourceConfigMapper;

    @Autowired
    private ApplicationEvents applicationEvents;


    private Object originalStorageTypeEnumFileServiceMap;

    @BeforeEach
    void setUp() {
        backupStorageTypeMaps();
        setStorageTypeMaps();
        org.mockito.Mockito.when(systemConfigService.getSystemConfig()).thenReturn(new SystemConfigDTO());
    }

    @AfterEach
    void tearDown() {
        clearStorageSourceContext();
        restoreStorageTypeMaps();
    }

    @Nested
    @DisplayName("saveStorageSource")
    class SaveStorageSourceTest {

        @Test
        @DisplayName("启用状态保存后应在事务提交后初始化上下文")
        void saveStorageSource_enabled_shouldInitContextAfterCommit() {
            SaveStorageSourceRequest request = createSaveRequest("enabled-storage", "enabled-key", true);

            SaveStorageSourceResult result = storageSourceService.saveStorageSource(request);
            Integer storageId = result.getId();

            StorageSource storageSource = storageSourceMapper.selectById(storageId);
            assertNotNull(storageSource);
            assertEquals("enabled-key", storageSource.getKey());
            assertTrue(StorageSourceContext.getByStorageId(storageId).isInitialized());
            assertNotNull(result.getInitializationInfo());
            assertTrue(result.getInitializationInfo().isSuccess());
            assertTrue(InitializationInfoBO.getInitializationInfo(storageId).isSuccess());
        }

        @Test
        @DisplayName("新建时默认搜索全部，编辑时保存选择的搜索模式，省略时保留原值")
        void saveStorageSource_keepsSelectedSearchMode() {
            SaveStorageSourceRequest request = createSaveRequest("缓存搜索", "cache-search", false);
            request.setSearchMode(null);
            Integer id = storageSourceService.saveStorageSource(request).getId();
            assertEquals(SearchModeEnum.SEARCH_ALL_MODE, storageSourceMapper.selectById(id).getSearchMode());

            request.setId(id);
            request.setSearchMode(SearchModeEnum.SEARCH_CACHE_MODE);
            storageSourceService.saveStorageSource(request);
            assertEquals(SearchModeEnum.SEARCH_CACHE_MODE, storageSourceMapper.selectById(id).getSearchMode());

            request.setSearchMode(null);
            storageSourceService.saveStorageSource(request);
            assertEquals(SearchModeEnum.SEARCH_CACHE_MODE, storageSourceMapper.selectById(id).getSearchMode());
        }

        @Test
        @DisplayName("停用状态保存后应跳过上下文初始化")
        void saveStorageSource_disabled_shouldSkipInit() {
            SaveStorageSourceRequest request = createSaveRequest("disabled-storage", "disabled-key", false);

            SaveStorageSourceResult result = storageSourceService.saveStorageSource(request);
            Integer storageId = result.getId();

            StorageSource storageSource = storageSourceMapper.selectById(storageId);
            assertNotNull(storageSource);
            assertThrows(im.zhaojun.zfile.core.exception.biz.InvalidStorageSourceBizException.class,
                    () -> StorageSourceContext.getByStorageId(storageId));
            assertNull(result.getInitializationInfo());
            assertNull(InitializationInfoBO.getInitializationInfo(storageId));
        }

        @Test
        @DisplayName("初始化失败时应保留存储源并返回失败信息")
        void saveStorageSource_initFail_shouldReturnInitializationInfo() {
            SaveStorageSourceRequest request = createSaveRequest("fail-storage", "fail-key", true);
            request.getStorageSourceAllParam().setEndPoint("init-fail");

            SaveStorageSourceResult result = storageSourceService.saveStorageSource(request);
            Integer storageId = result.getId();

            assertNotNull(storageSourceMapper.selectById(storageId));
            assertThrows(im.zhaojun.zfile.core.exception.biz.InvalidStorageSourceBizException.class,
                    () -> StorageSourceContext.getByStorageId(storageId));
            assertNotNull(result.getInitializationInfo());
            assertFalse(result.getInitializationInfo().isSuccess());
            assertTrue(result.getInitializationInfo().getMsg().contains("模拟初始化失败"));
            assertFalse(InitializationInfoBO.getInitializationInfo(storageId).isSuccess());
        }

    }

    @Nested
    @DisplayName("deleteById")
    class DeleteByIdTest {

        @Test
        @DisplayName("删除时应发布删除事件并清理上下文")
        void deleteById_shouldPublishDeleteEventAndDestroyContext() {
            Integer storageId = storageSourceService.saveStorageSource(createSaveRequest("delete-storage", "delete-key", true)).getId();
            long beforeDeleteEventCount = applicationEvents.stream(StorageSourceDeleteEvent.class).count();

            storageSourceService.deleteById(storageId);

            assertNull(storageSourceMapper.selectById(storageId));
            assertNull(StorageSourceContext.getByStorageKey("delete-key"));
            assertEquals(beforeDeleteEventCount + 1, applicationEvents.stream(StorageSourceDeleteEvent.class).count());
        }

    }

    @Nested
    @DisplayName("licenseLimit")
    class LicenseLimitTest {

        @Test
        @DisplayName("免费版达到或超过 8 个存储源后阻止新增和复制，但不影响编辑已有存储源")
        void storageLimit_blocksCreateAndCopy_butAllowsEditExisting() {
            List<Integer> createdIds = new ArrayList<>();
            try {
                // 通过直接落库模拟旧版本升级后已存在 9 个存储源的场景
                long current = storageSourceMapper.selectCount(null);
                for (long i = current; i < 9; i++) {
                    StorageSource existing = new StorageSource();
                    existing.setName("legacy-" + i);
                    existing.setKey("legacy-key-" + i);
                    existing.setType(StorageTypeEnum.LOCAL);
                    existing.setEnable(false);
                    existing.setOrderNum((int) i);
                    existing.setSearchEnable(false);
                    existing.setSearchMode(SearchModeEnum.SEARCH_ALL_MODE);
                    existing.setCompatibilityReadme(false);
                    existing.setGalleryMode(GalleryModeEnum.OFF);
                    existing.setGalleryAutoRatio(70);
                    existing.setGalleryAutoMinImageCount(3);
                    storageSourceMapper.insert(existing);
                    createdIds.add(existing.getId());
                }

                Integer existingId = createdIds.getFirst();
                SaveStorageSourceRequest editRequest = createSaveRequest("legacy-renamed", "legacy-key-renamed", false);
                editRequest.setId(existingId);
                assertEquals(existingId, storageSourceService.saveStorageSource(editRequest).getId());
                assertEquals("legacy-renamed", storageSourceMapper.selectById(existingId).getName());

                BizException createError = assertThrows(BizException.class,
                        () -> storageSourceService.saveStorageSource(createSaveRequest("over-limit", "over-limit", false)));
                assertEquals(ErrorCode.BIZ_LICENSE_STORAGE_LIMIT_EXCEEDED.getCode(), createError.getCode());

                CopyStorageSourceRequest copyRequest = new CopyStorageSourceRequest();
                copyRequest.setFromId(existingId);
                copyRequest.setToName("copied-over-limit");
                copyRequest.setToKey("copied-over-limit");
                BizException copyError = assertThrows(BizException.class, () -> storageSourceService.copy(copyRequest));
                assertEquals(ErrorCode.BIZ_LICENSE_STORAGE_LIMIT_EXCEEDED.getCode(), copyError.getCode());
            } finally {
                for (Integer id : createdIds) {
                    storageSourceMapper.deleteById(id);
                }
            }
        }

    }

    private SaveStorageSourceRequest createSaveRequest(String name, String key, boolean enable) {
        SaveStorageSourceRequest request = new SaveStorageSourceRequest();
        request.setName(name);
        request.setKey(key);
        request.setType(StorageTypeEnum.LOCAL);
        request.setEnable(enable);
        request.setSearchEnable(false);
        request.setSearchMode(SearchModeEnum.SEARCH_ALL_MODE);
        request.setOrderNum(1);
        request.setCompatibilityReadme(false);
        request.setGalleryMode(GalleryModeEnum.OFF);
        request.setGalleryAutoRatio(70);
        request.setGalleryAutoMinImageCount(3);
        StorageSourceAllParamDTO allParamDTO = new StorageSourceAllParamDTO();
        allParamDTO.setEndPoint("https://oss.example.com");
        allParamDTO.setFilePath(System.getProperty("java.io.tmpdir"));
        request.setStorageSourceAllParam(allParamDTO);
        return request;
    }

    private void backupStorageTypeMaps() {
        if (originalStorageTypeEnumFileServiceMap == null) {
            originalStorageTypeEnumFileServiceMap = getStaticField("storageTypeEnumFileServiceMap");
        }
    }

    private void setStorageTypeMaps() {
        StubStorageFileService stubStorageFileService = new StubStorageFileService();
        setStaticField("storageTypeEnumFileServiceMap", Map.of(StorageTypeEnum.LOCAL, stubStorageFileService));
    }

    private void restoreStorageTypeMaps() {
        if (originalStorageTypeEnumFileServiceMap != null) {
            setStaticField("storageTypeEnumFileServiceMap", originalStorageTypeEnumFileServiceMap);
        }
    }

    private void clearStorageSourceContext() {
        try {
            StorageSourceContextTestSupport.clear();

            Field initCacheField = InitializationInfoBO.class.getDeclaredField("INITIALIZATION_INFO_CACHE");
            initCacheField.setAccessible(true);
            Object cache = initCacheField.get(null);
            cache.getClass().getMethod("clear").invoke(cache);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("清理存储源上下文失败", e);
        }
    }

    private Object getStaticField(String fieldName) {
        try {
            Field field = StorageSourceContext.class.getDeclaredField(fieldName);
            field.setAccessible(true);
            return field.get(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("读取静态字段失败: " + fieldName, e);
        }
    }

    private void setStaticField(String fieldName, Object value) {
        try {
            Field field = StorageSourceContext.class.getDeclaredField(fieldName);
            field.setAccessible(true);
            field.set(null, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("设置静态字段失败: " + fieldName, e);
        }
    }

    @Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
    public static class StubStorageFileService extends AbstractBaseFileService<StubStorageParam> {

        @Override
        public void init() {
        }

        @Override
        public StorageSourceMetadata getStorageSourceMetadata() {
            return new StorageSourceMetadata();
        }

        @Override
        public List<FileItemResult> fileList(String folderPath) {
            if ("init-fail".equals(param.endPoint)) {
                throw new IllegalStateException("模拟初始化失败");
            }
            return List.of();
        }

        @Override
        public FileItemResult getFileItem(String pathAndName) {
            return null;
        }

        @Override
        public boolean newFolder(String path, String name) {
            return false;
        }

        @Override
        public boolean deleteFile(String path, String name) {
            return false;
        }

        @Override
        public boolean deleteFolder(String path, String name) {
            return false;
        }

        @Override
        public boolean copyFile(String path, String name, String targetPath, String targetName) {
            return false;
        }

        @Override
        public boolean copyFolder(String path, String name, String targetPath, String targetName) {
            return false;
        }

        @Override
        public boolean moveFile(String path, String name, String targetPath, String targetName) {
            return false;
        }

        @Override
        public boolean moveFolder(String path, String name, String targetPath, String targetName) {
            return false;
        }

        @Override
        public boolean renameFile(String path, String name, String newName) {
            return false;
        }

        @Override
        public boolean renameFolder(String path, String name, String newName) {
            return false;
        }

        @Override
        public String getUploadUrl(String path, String name, Long size) {
            return null;
        }

        @Override
        public String getDownloadUrl(String pathAndName) {
            return null;
        }

        @Override
        public StorageTypeEnum getStorageTypeEnum() {
            return StorageTypeEnum.LOCAL;
        }

    }

    public static class StubStorageParam implements IStorageParam {

        @StorageParamItem(order = 1, key = "endPoint", name = "接入点", group = StorageParamItem.GROUP_CONNECTION)
        private String endPoint;

    }

}