package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.password.model.dto.VerifyResultDTO;
import im.zhaojun.zfile.module.password.service.PasswordConfigService;
import im.zhaojun.zfile.module.readme.model.ResolvedReadme;
import im.zhaojun.zfile.module.readme.model.enums.ReadmeDisplayModeEnum;
import im.zhaojun.zfile.module.readme.service.ReadmeConfigService;
import im.zhaojun.zfile.module.storage.constant.StorageConfigConstant;
import im.zhaojun.zfile.module.storage.context.StorageSourceContext;
import im.zhaojun.zfile.module.storage.convert.StorageSourceConvert;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceMapper;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceAllParamDTO;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.enums.GalleryModeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.IStorageParam;
import im.zhaojun.zfile.module.storage.model.request.base.FileListConfigRequest;
import im.zhaojun.zfile.module.storage.model.request.base.SaveStorageSourceRequest;
import im.zhaojun.zfile.module.storage.model.request.admin.CopyStorageSourceRequest;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.model.result.SaveStorageSourceResult;
import im.zhaojun.zfile.module.storage.model.result.StorageSourceConfigResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.user.service.UserQueryService;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import im.zhaojun.zfile.testutil.SpringUtilTestSupport;
import im.zhaojun.zfile.testutil.StorageSourceContextTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mapstruct.factory.Mappers;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link StorageSourceService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("StorageSourceService 单元测试")
class StorageSourceServiceTest {

    @Mock
    private StorageSourceMapper storageSourceMapper;

    @Mock
    private StorageSourceQueryService storageSourceQueryService;

    @Mock
    private StorageSourcePersistenceService storageSourcePersistenceService;

    @Mock
    private StorageSourceTransactionService storageSourceTransactionService;

    @Spy
    private StorageSourceConvert storageSourceConvert = Mappers.getMapper(StorageSourceConvert.class);

    @Mock
    private StorageSourceConfigService storageSourceConfigService;

    @Mock
    private PasswordConfigService passwordConfigService;

    @Mock
    private UserStorageSourceService userStorageSourceService;

    @Mock
    private ReadmeConfigService readmeConfigService;

    @Mock
    private StorageSourceAuditRecorder storageSourceAuditRecorder;

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private StorageSourceLicensePolicy storageSourceLicensePolicy;

    @InjectMocks
    private StorageSourceService storageSourceService;

    @AfterEach
    void tearDown() throws Exception {
        StorageSourceContextTestSupport.clear();
        setZFileAuthUserService(null);
    }

    @Nested
    @DisplayName("getStorageConfigSource")
    class GetStorageConfigSourceTest {

        @Test
        @DisplayName("密码校验失败时不应读取 readme")
        void getStorageConfigSource_passwordFailed_shouldNotReadReadme() throws Exception {
            setZFileAuthUserService(org.mockito.Mockito.mock(UserQueryService.class));
            StorageSource storageSource = createStorageSource(1, "local");
            StorageSourceContextTestSupport.register("local", 1, new DummyFileService(1, "/user/"));

            when(storageSourceQueryService.findByStorageKey("local")).thenReturn(storageSource);
            when(passwordConfigService.verifyPassword(1, "/user/docs/", "bad"))
                    .thenReturn(VerifyResultDTO.fail(ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_ERROR));
            when(userStorageSourceService.getCurrentUserPermissionMapByStorageId(1)).thenReturn(new HashMap<>());
            when(userStorageSourceService.getByUserIdAndStorageId(anyInt(), eq(1))).thenReturn(null);

            FileListConfigRequest request = new FileListConfigRequest();
            request.setStorageKey("local");
            request.setPath("/docs/");
            request.setPassword("bad");

            StorageSourceConfigResult result = storageSourceService.getStorageConfigSource(request);

            assertEquals(1, result.getStorageId());
            assertNull(result.getReadmeConfigId());
            assertNull(result.getReadmeText());
            verify(readmeConfigService, never()).getByStorageAndPath(anyInt(), eq("/docs/"), eq(storageSource.getCompatibilityReadme()));
        }

        @ParameterizedTest
        @CsvSource({"9, TOP,", ", BOTTOM, /docs/ReadMe.md"})
        @DisplayName("密码验证通过时返回目录文档及对应的规则 ID 或文件路径")
        void returnsResolvedReadme(Integer ruleId, ReadmeDisplayModeEnum displayMode, String filePath) throws Exception {
            setZFileAuthUserService(org.mockito.Mockito.mock(UserQueryService.class));
            StorageSource storageSource = createStorageSource(1, "local");
            storageSource.setCompatibilityReadme(true);
            ResolvedReadme readme = new ResolvedReadme(ruleId, "目录说明", displayMode, filePath);
            StorageSourceContextTestSupport.register("local", 1, new DummyFileService(1, "/user/"));

            when(storageSourceQueryService.findByStorageKey("local")).thenReturn(storageSource);
            when(passwordConfigService.verifyPassword(1, "/user/docs/", null)).thenReturn(VerifyResultDTO.success());
            when(readmeConfigService.getByStorageAndPath(1, "/docs/", true)).thenReturn(readme);
            when(userStorageSourceService.getCurrentUserPermissionMapByStorageId(1)).thenReturn(new HashMap<>());
            when(userStorageSourceService.getByUserIdAndStorageId(anyInt(), eq(1))).thenReturn(null);

            FileListConfigRequest request = new FileListConfigRequest();
            request.setStorageKey("local");
            request.setPath("/docs/");

            StorageSourceConfigResult result = storageSourceService.getStorageConfigSource(request);

            assertEquals(1, result.getStorageId());
            assertEquals(ruleId, result.getReadmeConfigId());
            assertEquals(filePath, result.getReadmeFilePath());
            assertEquals(displayMode, result.getReadmeDisplayMode());
            assertEquals("目录说明", result.getReadmeText());
        }

    }

    @Nested
    @DisplayName("deleteById")
    class DeleteByIdTest {

        @Test
        @DisplayName("存储源不存在时应抛出业务异常且不执行级联删除")
        void deleteById_storageMissing_shouldThrow() {
            when(storageSourceQueryService.findById(404)).thenReturn(null);

            BizException exception = assertThrows(BizException.class, () -> storageSourceService.deleteById(404));

            assertEquals(ErrorCode.BIZ_STORAGE_NOT_FOUND.getCode(), exception.getCode());
            verify(storageSourceTransactionService, never()).deleteStorageSourceCascade(org.mockito.ArgumentMatchers.any());
        }

        @Test
        @DisplayName("删除成功应原子级联删除后再销毁运行时上下文")
        void deleteById_success_shouldCascadeDeleteAndDestroyContext() throws Exception {
            StorageSource storageSource = createStorageSource(1, "local");
            DummyFileService fileService = new DummyFileService(1, "/user/");
            StorageSourceContextTestSupport.register("local", 1, fileService);
            when(storageSourceQueryService.findById(1)).thenReturn(storageSource);

            StorageSource result = storageSourceService.deleteById(1);

            assertEquals(storageSource, result);
            assertTrue(fileService.destroyed);
            assertNull(StorageSourceContext.getByStorageKey("local"));
            verify(storageSourceTransactionService).deleteStorageSourceCascade(storageSource);
        }

    }

    @Nested
    @DisplayName("readme 兼容模式")
    class ChangeCompatibilityReadmeTest {

        @Test
        @DisplayName("修改兼容模式后落库并记录新旧状态")
        void changeCompatibilityReadme_existingStorage_updatesAndAudits() {
            StorageSource storageSource = createStorageSource(1, "local");
            storageSource.setCompatibilityReadme(false);
            when(storageSourceQueryService.findById(1)).thenReturn(storageSource);

            storageSourceService.changeCompatibilityReadme(1, true);

            assertTrue(storageSource.getCompatibilityReadme());
            verify(storageSourcePersistenceService).updateById(storageSource);
            verify(storageSourceAuditRecorder).recordCompatibilityReadme(1, storageSource, false, true);
        }

        @Test
        @DisplayName("存储源不存在时拒绝修改兼容模式")
        void changeCompatibilityReadme_storageMissing_throws() {
            when(storageSourceQueryService.findById(404)).thenReturn(null);

            BizException exception = assertThrows(BizException.class,
                    () -> storageSourceService.changeCompatibilityReadme(404, true));

            assertEquals(ErrorCode.BIZ_STORAGE_NOT_FOUND.getCode(), exception.getCode());
            verify(storageSourcePersistenceService, never()).updateById(any());
        }

    }

    @Nested
    @DisplayName("存储源启停")
    class EnableDisableTest {

        @Test
        @DisplayName("启用存储源后更新状态、记录审计并初始化上下文")
        void enable_existingStorage_updatesAndInitializes() throws Exception {
            StorageSource storageSource = createStorageSource(1, "local");
            storageSource.setEnable(false);
            when(storageSourceQueryService.findById(1)).thenReturn(storageSource);
            when(storageSourceConfigService.selectStorageConfigByStorageId(1)).thenReturn(List.of());
            DummyFileService prototype = new DummyFileService(null, "/");
            Object previousBeanFactory = SpringUtilTestSupport.install(prototype);
            try (AutoCloseable ignored = StorageSourceContextTestSupport.useStorageTypes(prototype)) {
                storageSourceService.enable(1);
            } finally {
                SpringUtilTestSupport.restore(previousBeanFactory);
            }

            assertTrue(storageSource.getEnable());
            verify(storageSourcePersistenceService).updateById(storageSource);
            verify(storageSourceAuditRecorder).recordEnable(1, storageSource, false);
            assertSame(prototype, StorageSourceContext.getByStorageId(1));
            assertSame(prototype, StorageSourceContext.getByStorageKey("local"));
        }

        @Test
        @DisplayName("停用存储源后更新状态并记录审计")
        void disable_existingStorage_updatesAndAudits() {
            StorageSource storageSource = createStorageSource(1, "local");
            storageSource.setEnable(true);
            when(storageSourceQueryService.findById(1)).thenReturn(storageSource);

            storageSourceService.disable(1);

            assertFalse(storageSource.getEnable());
            verify(storageSourcePersistenceService).updateById(storageSource);
            verify(storageSourceAuditRecorder).recordDisable(1, storageSource, true);
        }

        @Test
        @DisplayName("存储源不存在时拒绝启用")
        void enable_storageMissing_throws() {
            when(storageSourceQueryService.findById(404)).thenReturn(null);

            BizException exception = assertThrows(BizException.class, () -> storageSourceService.enable(404));

            assertEquals(ErrorCode.BIZ_STORAGE_NOT_FOUND.getCode(), exception.getCode());
            verify(storageSourcePersistenceService, never()).updateById(any());
        }

        @Test
        @DisplayName("存储源不存在时拒绝停用")
        void disable_storageMissing_throws() {
            when(storageSourceQueryService.findById(404)).thenReturn(null);

            BizException exception = assertThrows(BizException.class, () -> storageSourceService.disable(404));

            assertEquals(ErrorCode.BIZ_STORAGE_NOT_FOUND.getCode(), exception.getCode());
            verify(storageSourcePersistenceService, never()).updateById(any());
        }

    }

    @Nested
    @DisplayName("saveStorageSource")
    class SaveStorageSourceTest {

        @ParameterizedTest
        @CsvSource({"ONE_DRIVE,new-access,", "ONE_DRIVE,,new-refresh", "ONE_DRIVE,******,new-refresh",
                "ONE_DRIVE,new-access,••••••", "OPEN115,new-access,", "OPEN115,******,new-refresh"})
        @DisplayName("重新授权缺少成对令牌或携带占位符时中止保存")
        void saveStorageSource_invalidReauthorizedTokens(StorageTypeEnum type, String access, String refresh) {
            SaveStorageSourceRequest request = createSaveRequest(1, false);
            request.setType(type);
            request.setReauthorized(true);
            request.getStorageSourceAllParam().setAccessToken(access);
            request.getStorageSourceAllParam().setRefreshToken(refresh);
            BizException error = assertThrows(BizException.class, () -> storageSourceService.saveStorageSource(request));
            assertEquals(ErrorCode.BIZ_BAD_REQUEST.getCode(), error.getCode());
            org.mockito.Mockito.verifyNoInteractions(storageSourceTransactionService, storageSourceConvert);
        }

        @Test
        @DisplayName("新增存储源别名为空时应通过格式校验")
        void saveStorageSource_createWithEmptyKey_shouldPassValidation() {
            SaveStorageSourceRequest request = createSaveRequest(null, false);
            request.setKey("");
            StorageSource entity = createStorageSource(null, "");
            StorageSource dbResult = createStorageSource(2, "2");
            dbResult.setEnable(false);

            when(storageSourceConvert.saveRequestToEntity(request)).thenReturn(entity);
            when(storageSourceTransactionService.saveStorageSourceData(entity, request, true)).thenReturn(2);
            when(storageSourceQueryService.findById(2)).thenReturn(dbResult);
            when(storageSourceConfigService.selectStorageConfigByStorageId(2)).thenReturn(List.of());

            SaveStorageSourceResult result = storageSourceService.saveStorageSource(request);

            assertEquals(2, result.getId());
            verify(systemConfigService, never()).getSystemConfig();
            verify(storageSourceTransactionService).saveStorageSourceData(entity, request, true);
        }

        @Test
        @DisplayName("存储源别名命中新增固定路由时应拒绝")
        void saveStorageSource_reservedFavorite_shouldThrow() {
            SaveStorageSourceRequest request = createSaveRequest(null, true);
            request.setKey("FaVoRiTe");

            BizException exception = assertThrows(BizException.class,
                    () -> storageSourceService.saveStorageSource(request));

            assertEquals(ErrorCode.BIZ_STORAGE_KEY_RESERVED.getCode(), exception.getCode());
            verify(storageSourceTransactionService, never()).saveStorageSourceData(any(), any(), eq(true));
        }

        @Test
        @DisplayName("存储源别名包含斜杠时应拒绝")
        void saveStorageSource_multiplePathSegments_shouldThrow() {
            SaveStorageSourceRequest request = createSaveRequest(null, true);
            request.setKey("local/test");

            BizException exception = assertThrows(BizException.class,
                    () -> storageSourceService.saveStorageSource(request));

            assertEquals(ErrorCode.BIZ_STORAGE_KEY_INVALID.getCode(), exception.getCode());
            verify(storageSourceTransactionService, never()).saveStorageSourceData(any(), any(), eq(true));
        }

        @Test
        @DisplayName("存储源别名与当前直链前缀重名时应拒绝")
        void saveStorageSource_currentDirectLinkPrefix_shouldThrow() {
            SaveStorageSourceRequest request = createSaveRequest(null, true);
            request.setKey("download");
            SystemConfigDTO systemConfig = new SystemConfigDTO();
            systemConfig.setDirectLinkPrefix("DownLoad");
            when(systemConfigService.getSystemConfig()).thenReturn(systemConfig);

            BizException exception = assertThrows(BizException.class,
                    () -> storageSourceService.saveStorageSource(request));

            assertEquals(ErrorCode.BIZ_STORAGE_KEY_RESERVED.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("更新停用存储源时应销毁旧上下文且不读取配置初始化")
        void saveStorageSource_updateDisabled_shouldDestroyOldContextAndSkipInit() throws Exception {
            SaveStorageSourceRequest request = createSaveRequest(1, false);
            StorageSource entity = createStorageSource(1, "local");
            StorageSource oldStorageSource = createStorageSource(1, "local");
            oldStorageSource.setEnable(true);
            StorageSource dbResult = createStorageSource(1, "local");
            dbResult.setEnable(false);
            List<StorageSourceConfig> oldConfigList = List.of(createConfig("bucketName", "old-bucket"));
            List<StorageSourceConfig> newConfigList = List.of(createConfig("bucketName", "new-bucket"));
            DummyFileService fileService = new DummyFileService(1, "/user/");
            StorageSourceContextTestSupport.register("local", 1, fileService);

            when(systemConfigService.getSystemConfig()).thenReturn(new SystemConfigDTO());
            when(storageSourceConvert.saveRequestToEntity(request)).thenReturn(entity);
            when(storageSourceQueryService.findById(1)).thenReturn(oldStorageSource, dbResult);
            when(storageSourceTransactionService.saveStorageSourceData(entity, request, false)).thenReturn(1);
            when(storageSourceConfigService.selectStorageConfigByStorageId(1))
                    .thenReturn(oldConfigList, newConfigList);

            SaveStorageSourceResult result = storageSourceService.saveStorageSource(request);

            assertEquals(1, result.getId());
            assertNull(result.getInitializationInfo());
            assertTrue(fileService.destroyed);
            verify(storageSourceConfigService, times(2)).selectStorageConfigByStorageId(1);
            // 审计明细内容（脱敏 / 变更字段顺序）由 StorageSourceAuditRecorderTest 验证，此处仅校验编排委托
            verify(storageSourceAuditRecorder).recordSave(eq(false), eq(1), eq(oldStorageSource), eq(dbResult),
                    eq(oldConfigList), eq(newConfigList), isNull());
        }

        @Test
        @DisplayName("新增启用存储源初始化失败时应返回失败状态，不回滚已提交数据")
        void saveStorageSource_createEnabledInitFailed_shouldReturnFailureInfo() {
            SaveStorageSourceRequest request = createSaveRequest(null, true);
            StorageSource entity = createStorageSource(null, "local");
            StorageSource dbResult = createStorageSource(2, "local");
            dbResult.setEnable(true);
            StorageSourceConfig newConfig = createConfig("bucketName", "create-bucket");

            when(systemConfigService.getSystemConfig()).thenReturn(new SystemConfigDTO());
            when(storageSourceConvert.saveRequestToEntity(request)).thenReturn(entity);
            when(storageSourceTransactionService.saveStorageSourceData(entity, request, true)).thenReturn(2);
            when(storageSourceQueryService.findById(2)).thenReturn(dbResult);
            when(storageSourceConfigService.selectStorageConfigByStorageId(2)).thenReturn(List.of(newConfig));

            SaveStorageSourceResult result = storageSourceService.saveStorageSource(request);

            assertEquals(2, result.getId());
            assertEquals(false, result.getInitializationInfo().isSuccess());
            verify(storageSourceConfigService).selectStorageConfigByStorageId(2);
            // 初始化失败应作为失败审计录入，失败明细由 StorageSourceAuditRecorderTest 验证
            verify(storageSourceAuditRecorder).recordSave(eq(true), eq(2), isNull(), eq(dbResult),
                    any(), eq(List.of(newConfig)), any());
        }

        @Test
        @DisplayName("编辑未重新授权: 保存时 token 被库中现值覆盖, 表单占位不写库")
        void saveStorageSource_editWithoutReauthorize_shouldPreserveDbToken() throws Exception {
            SaveStorageSourceRequest request = createSaveRequest(1, false);
            StorageSourceAllParamDTO allParam = new StorageSourceAllParamDTO();
            allParam.setFilePath("/data");
            // 前端回显占位 + 过期快照
            allParam.setAccessToken(StorageConfigConstant.MASKED_TOKEN_PLACEHOLDER);
            allParam.setRefreshToken(StorageConfigConstant.MASKED_TOKEN_PLACEHOLDER);
            request.setStorageSourceAllParam(allParam);
            request.setReauthorized(false);

            StorageSource entity = createStorageSource(1, "local");
            StorageSource oldStorageSource = createStorageSource(1, "local");
            oldStorageSource.setEnable(true);
            StorageSource dbResult = createStorageSource(1, "local");
            dbResult.setEnable(false);
            List<StorageSourceConfig> oldConfigList = List.of(
                    createConfig(StorageConfigConstant.ACCESS_TOKEN_KEY, "db-access-token"),
                    createConfig(StorageConfigConstant.REFRESH_TOKEN_KEY, "db-refresh-token"));
            List<StorageSourceConfig> newConfigList = List.of(
                    createConfig(StorageConfigConstant.ACCESS_TOKEN_KEY, "db-access-token"));
            DummyFileService fileService = new DummyFileService(1, "/user/");
            StorageSourceContextTestSupport.register("local", 1, fileService);

            when(systemConfigService.getSystemConfig()).thenReturn(new SystemConfigDTO());
            when(storageSourceConvert.saveRequestToEntity(request)).thenReturn(entity);
            when(storageSourceQueryService.findById(1)).thenReturn(oldStorageSource, dbResult);
            when(storageSourceTransactionService.saveStorageSourceData(entity, request, false)).thenReturn(1);
            when(storageSourceConfigService.selectStorageConfigByStorageId(1)).thenReturn(oldConfigList, newConfigList);

            storageSourceService.saveStorageSource(request);

            // 保存前 token 被库中现值覆盖, 占位 / 过期快照不会写库
            assertEquals("db-access-token", request.getStorageSourceAllParam().getAccessToken());
            assertEquals("db-refresh-token", request.getStorageSourceAllParam().getRefreshToken());
        }

        @Test
        @DisplayName("编辑重新授权: 保存时采用表单新 token, 不被库值覆盖")
        void saveStorageSource_editWithReauthorize_shouldUseFormToken() throws Exception {
            SaveStorageSourceRequest request = createSaveRequest(1, false);
            StorageSourceAllParamDTO allParam = new StorageSourceAllParamDTO();
            allParam.setFilePath("/data");
            allParam.setAccessToken("new-form-access-token");
            allParam.setRefreshToken("new-form-refresh-token");
            request.setStorageSourceAllParam(allParam);
            request.setReauthorized(true);

            StorageSource entity = createStorageSource(1, "local");
            StorageSource oldStorageSource = createStorageSource(1, "local");
            oldStorageSource.setEnable(true);
            StorageSource dbResult = createStorageSource(1, "local");
            dbResult.setEnable(false);
            List<StorageSourceConfig> oldConfigList = List.of(
                    createConfig(StorageConfigConstant.ACCESS_TOKEN_KEY, "db-access-token"));
            List<StorageSourceConfig> newConfigList = List.of(
                    createConfig(StorageConfigConstant.ACCESS_TOKEN_KEY, "new-form-access-token"));
            DummyFileService fileService = new DummyFileService(1, "/user/");
            StorageSourceContextTestSupport.register("local", 1, fileService);

            when(systemConfigService.getSystemConfig()).thenReturn(new SystemConfigDTO());
            when(storageSourceConvert.saveRequestToEntity(request)).thenReturn(entity);
            when(storageSourceQueryService.findById(1)).thenReturn(oldStorageSource, dbResult);
            when(storageSourceTransactionService.saveStorageSourceData(entity, request, false)).thenReturn(1);
            when(storageSourceConfigService.selectStorageConfigByStorageId(1)).thenReturn(oldConfigList, newConfigList);

            storageSourceService.saveStorageSource(request);

            // 重新授权: 采用表单新 token, 不保留库值
            assertEquals("new-form-access-token", request.getStorageSourceAllParam().getAccessToken());
            assertEquals("new-form-refresh-token", request.getStorageSourceAllParam().getRefreshToken());
        }

        @Test
        @DisplayName("本地存储源文件路径为文件系统根时应拒绝保存")
        void saveStorageSource_localRootFilePath_shouldThrow() {
            SaveStorageSourceRequest request = createSaveRequest(null, false);
            request.getStorageSourceAllParam().setFilePath(File.listRoots()[0].getAbsolutePath());

            BizException exception = assertThrows(BizException.class,
                    () -> storageSourceService.saveStorageSource(request));

            assertEquals(ErrorCode.BIZ_STORAGE_LOCAL_FILE_PATH_INVALID.getCode(), exception.getCode());
            verify(storageSourceConvert, never()).saveRequestToEntity(any());
        }

        @Test
        @DisplayName("本地存储源文件路径为空或相对路径时应拒绝保存")
        void saveStorageSource_localBlankOrRelativeFilePath_shouldThrow() {
            SaveStorageSourceRequest blankRequest = createSaveRequest(null, false);
            blankRequest.getStorageSourceAllParam().setFilePath(" ");
            assertThrows(BizException.class, () -> storageSourceService.saveStorageSource(blankRequest));

            SaveStorageSourceRequest relativeRequest = createSaveRequest(null, false);
            relativeRequest.getStorageSourceAllParam().setFilePath("relative/path");

            BizException exception = assertThrows(BizException.class,
                    () -> storageSourceService.saveStorageSource(relativeRequest));

            assertEquals(ErrorCode.BIZ_STORAGE_LOCAL_FILE_PATH_INVALID.getCode(), exception.getCode());
            verify(storageSourceConvert, never()).saveRequestToEntity(any());
        }

        @Test
        @DisplayName("非本地存储源不校验文件路径")
        void saveStorageSource_nonLocalType_shouldSkipFilePathValidation() {
            SaveStorageSourceRequest request = createSaveRequest(null, false);
            request.setType(StorageTypeEnum.WEBDAV);
            request.getStorageSourceAllParam().setFilePath(null);
            StorageSource entity = createStorageSource(null, "webdav");
            entity.setType(StorageTypeEnum.WEBDAV);
            StorageSource dbResult = createStorageSource(2, "webdav");
            dbResult.setType(StorageTypeEnum.WEBDAV);
            dbResult.setEnable(false);

            when(storageSourceConvert.saveRequestToEntity(request)).thenReturn(entity);
            when(storageSourceTransactionService.saveStorageSourceData(entity, request, true)).thenReturn(2);
            when(storageSourceQueryService.findById(2)).thenReturn(dbResult);
            when(storageSourceConfigService.selectStorageConfigByStorageId(2)).thenReturn(List.of());

            SaveStorageSourceResult result = storageSourceService.saveStorageSource(request);

            assertEquals(2, result.getId());
            verify(storageSourceLicensePolicy).checkCanCreateStorageSource();
            verify(storageSourceTransactionService).saveStorageSourceData(entity, request, true);
        }

        @Test
        @DisplayName("新增存储源超过配额上限时在写事务前拒绝")
        void saveStorageSource_createOverLimit_shouldRejectBeforeTransaction() {
            SaveStorageSourceRequest request = createSaveRequest(null, false);
            org.mockito.Mockito.doThrow(new BizException(ErrorCode.BIZ_LICENSE_STORAGE_LIMIT_EXCEEDED))
                    .when(storageSourceLicensePolicy).checkCanCreateStorageSource();

            BizException exception = assertThrows(BizException.class,
                    () -> storageSourceService.saveStorageSource(request));

            assertEquals(ErrorCode.BIZ_LICENSE_STORAGE_LIMIT_EXCEEDED.getCode(), exception.getCode());
            verify(storageSourceTransactionService, never()).saveStorageSourceData(any(), any(), eq(true));
        }

    }

    @Nested
    @DisplayName("copy")
    class CopyTest {

        @Test
        @DisplayName("复制存储源时不得绕过保留词校验")
        void copy_reservedKey_shouldThrow() {
            CopyStorageSourceRequest request = new CopyStorageSourceRequest();
            request.setFromId(1);
            request.setToName("复制存储源");
            request.setToKey("webdav");

            BizException exception = assertThrows(BizException.class, () -> storageSourceService.copy(request));

            assertEquals(ErrorCode.BIZ_STORAGE_KEY_RESERVED.getCode(), exception.getCode());
            verify(storageSourceTransactionService, never()).copyStorageSourceData(any(), any());
        }

        @Test
        @DisplayName("复制存储源超过配额上限时在写事务前拒绝")
        void copy_overLimit_shouldRejectBeforeTransaction() {
            CopyStorageSourceRequest request = new CopyStorageSourceRequest();
            request.setFromId(1);
            request.setToName("复制存储源");
            request.setToKey("copy-local");
            when(storageSourceQueryService.findByStorageKey("copy-local")).thenReturn(null);
            when(storageSourceQueryService.findById(1)).thenReturn(createStorageSource(1, "local"));
            org.mockito.Mockito.doThrow(new BizException(ErrorCode.BIZ_LICENSE_STORAGE_LIMIT_EXCEEDED))
                    .when(storageSourceLicensePolicy).checkCanCreateStorageSource();

            BizException exception = assertThrows(BizException.class, () -> storageSourceService.copy(request));

            assertEquals(ErrorCode.BIZ_LICENSE_STORAGE_LIMIT_EXCEEDED.getCode(), exception.getCode());
            verify(storageSourceTransactionService, never()).copyStorageSourceData(any(), any());
        }

    }

    private StorageSource createStorageSource(Integer id, String key) {
        StorageSource storageSource = new StorageSource();
        storageSource.setId(id);
        storageSource.setKey(key);
        storageSource.setName("测试存储源");
        storageSource.setType(StorageTypeEnum.LOCAL);
        storageSource.setCompatibilityReadme(true);
        return storageSource;
    }

    private SaveStorageSourceRequest createSaveRequest(Integer id, boolean enable) {
        SaveStorageSourceRequest request = new SaveStorageSourceRequest();
        request.setId(id);
        request.setName("测试存储源");
        request.setKey("local");
        request.setType(StorageTypeEnum.LOCAL);
        request.setEnable(enable);
        request.setGalleryMode(GalleryModeEnum.OFF);
        request.setGalleryAutoRatio(70);
        request.setGalleryAutoMinImageCount(3);
        StorageSourceAllParamDTO allParam = new StorageSourceAllParamDTO();
        allParam.setFilePath("/data");
        request.setStorageSourceAllParam(allParam);
        return request;
    }

    private StorageSourceConfig createConfig(String name, String value) {
        StorageSourceConfig config = new StorageSourceConfig();
        config.setName(name);
        config.setValue(value);
        config.setType(StorageTypeEnum.LOCAL);
        config.setStorageId(1);
        return config;
    }

    private void setZFileAuthUserService(UserQueryService userService) throws Exception {
        Field field = ZFileAuthUtil.class.getDeclaredField("userQueryService");
        field.setAccessible(true);
        field.set(null, userService);
    }

    private static class DummyFileService extends AbstractBaseFileService<DummyStorageParam> {

        private final String basePath;

        private boolean destroyed;

        DummyFileService(Integer storageId, String basePath) {
            this.storageId = storageId;
            this.basePath = basePath;
            this.isInitialized = true;
        }

        @Override
        public void init() {
        }

        @Override
        public StorageSourceMetadata getStorageSourceMetadata() {
            return new StorageSourceMetadata();
        }

        @Override
        public String getCurrentUserBasePath() {
            return basePath;
        }

        @Override
        public List<FileItemResult> fileList(String folderPath) {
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

        @Override
        public void destroy() {
            destroyed = true;
        }

    }

    /**
     * 存储源上下文用 Hutool 按类名反射实例化参数类，类和构造器须为 public。
     */
    public static class DummyStorageParam implements IStorageParam {

        public DummyStorageParam() {
        }

    }

}