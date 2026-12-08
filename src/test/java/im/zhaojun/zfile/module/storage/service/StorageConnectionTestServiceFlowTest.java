package im.zhaojun.zfile.module.storage.service;

import cn.hutool.extra.spring.SpringUtil;
import im.zhaojun.zfile.core.config.ZFileProperties;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.constant.StorageConfigConstant;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.storage.context.StorageSourceContext;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceAllParamDTO;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceInitDTO;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.IStorageParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.model.result.FilenameEncodingDetectResult;
import im.zhaojun.zfile.module.storage.model.result.StoragePathItemResult;
import im.zhaojun.zfile.module.storage.model.result.TestStorageConnectionResult;
import im.zhaojun.zfile.module.storage.model.result.WebdavCopyCapabilityResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.base.FilenameEncodingDetectable;
import im.zhaojun.zfile.module.storage.service.base.RefreshTokenService;
import im.zhaojun.zfile.module.user.service.UserStorageRootPathResolver;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import im.zhaojun.zfile.testutil.StorageSourceContextTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Scope;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.nio.file.Path;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

@ExtendWith(MockitoExtension.class)
@DisplayName("StorageConnectionTestService 连接测试与目录浏览流程")
class StorageConnectionTestServiceFlowTest {

    private static final List<String> LISTED_PATHS = new CopyOnWriteArrayList<>();

    private static final AtomicInteger DESTROYED = new AtomicInteger();

    private static final List<FileItemResult> LISTING = new CopyOnWriteArrayList<>();

    @Mock
    private ZFileProperties zFileProperties;

    @Mock
    private StorageSourceConfigService storageSourceConfigService;

    private StorageConnectionTestService service;

    private AnnotationConfigApplicationContext springContext;

    private Object originalSpringContext;

    private Object originalBeanFactory;

    private Object originalEnumMap;

    @BeforeEach
    void setUp() {
        service = new StorageConnectionTestService();
        ReflectionTestUtils.setField(service, "zFileProperties", zFileProperties);
        ReflectionTestUtils.setField(service, "storageSourceConfigService", storageSourceConfigService);
        LISTED_PATHS.clear();
        LISTING.clear();
        DESTROYED.set(0);

        springContext = new AnnotationConfigApplicationContext();
        springContext.getBeanFactory().registerSingleton("userStorageSourceService", mock(UserStorageSourceService.class));
        springContext.getBeanFactory().registerSingleton("userStorageRootPathResolver", mock(UserStorageRootPathResolver.class));
        springContext.register(LocalStub.class, WebdavTypeStub.class, FtpTypeStub.class);
        springContext.refresh();
        originalSpringContext = ReflectionTestUtils.getField(SpringUtil.class, "applicationContext");
        originalBeanFactory = ReflectionTestUtils.getField(SpringUtil.class, "beanFactory");
        ReflectionTestUtils.setField(SpringUtil.class, "applicationContext", springContext);
        ReflectionTestUtils.setField(SpringUtil.class, "beanFactory", null);

        originalEnumMap = ReflectionTestUtils.getField(StorageSourceContext.class, "storageTypeEnumFileServiceMap");
        LocalStub local = springContext.getBean(LocalStub.class);
        WebdavTypeStub webdav = springContext.getBean(WebdavTypeStub.class);
        FtpTypeStub ftp = springContext.getBean(FtpTypeStub.class);
        ReflectionTestUtils.setField(StorageSourceContext.class, "storageTypeEnumFileServiceMap",
                Map.of(StorageTypeEnum.LOCAL, local, StorageTypeEnum.WEBDAV, webdav, StorageTypeEnum.FTP, ftp));
    }

    @AfterEach
    void tearDown() {
        ReflectionTestUtils.setField(StorageSourceContext.class, "storageTypeEnumFileServiceMap", originalEnumMap);
        ReflectionTestUtils.setField(SpringUtil.class, "applicationContext", originalSpringContext);
        ReflectionTestUtils.setField(SpringUtil.class, "beanFactory", originalBeanFactory);
        springContext.close();
        StorageSourceContextTestSupport.clear();
    }

    @ParameterizedTest
    @ValueSource(strings = {"init-fail", "timeout"})
    @DisplayName("正式初始化或连接验证失败后释放驱动")
    void failedRegistrationDestroysDriver(String endpoint) {
        StorageSourceInitDTO definition = new StorageSourceInitDTO();
        definition.setType(StorageTypeEnum.LOCAL);
        definition.setId(42);
        definition.setName("local");
        definition.setKey("local");
        definition.setStorageSourceConfigList(endpointConfig(endpoint));

        assertThrows(RuntimeException.class, () -> StorageSourceContext.init(definition));
        assertEquals(1, DESTROYED.get());
        assertNull(StorageSourceContext.getByStorageKey("local"));
    }

    private static StorageSourceAllParamDTO allParam() {
        return new StorageSourceAllParamDTO();
    }

    private static List<StorageSourceConfig> endpointConfig(String endPoint) {
        StorageSourceConfig config = new StorageSourceConfig();
        config.setName("endPoint");
        config.setValue(endPoint);
        return new ArrayList<>(List.of(config));
    }

    private void stubConfigList(StorageTypeEnum type, String endPoint) {
        when(storageSourceConfigService.storageSourceAllParamToConfigList(anyInt(), eq(type), any()))
                .thenReturn(endpointConfig(endPoint));
    }

    @Nested
    @DisplayName("前置校验")
    class PreconditionTest {

        static Stream<Arguments> entries() {
            return Stream.of(
                    Arguments.of("testConnection",
                            (BiFunction<StorageConnectionTestService, StorageTypeEnum, Object>) (s, t) ->
                                    s.testConnection(t, allParam())),
                    Arguments.of("browsePath",
                            (BiFunction<StorageConnectionTestService, StorageTypeEnum, Object>) (s, t) ->
                                    s.browsePath(t, allParam(), "/")),
                    Arguments.of("probeWebdavCopyCapability",
                            (BiFunction<StorageConnectionTestService, StorageTypeEnum, Object>) (s, t) ->
                                    s.probeWebdavCopyCapability(t, allParam())),
                    Arguments.of("detectFilenameEncoding",
                            (BiFunction<StorageConnectionTestService, StorageTypeEnum, Object>) (s, t) ->
                                    s.detectFilenameEncoding(t, allParam())));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("entries")
        @DisplayName("演示站点禁止临时连接")
        void demoSite_shouldReject(String name, BiFunction<StorageConnectionTestService, StorageTypeEnum, Object> call) {
            when(zFileProperties.isDemoSite()).thenReturn(true);

            BizException ex = assertThrows(BizException.class, () -> call.apply(service, StorageTypeEnum.LOCAL));

            assertEquals(ErrorCode.DEMO_SITE_DISABLE_OPERATOR.getCode(), ex.getCode());
            verifyNoInteractions(storageSourceConfigService);
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("entries")
        @DisplayName("存储源类型为空时拒绝")
        void nullType_shouldReject(String name, BiFunction<StorageConnectionTestService, StorageTypeEnum, Object> call) {
            BizException ex = assertThrows(BizException.class, () -> call.apply(service, null));

            assertEquals(ErrorCode.BIZ_BAD_REQUEST.getCode(), ex.getCode());
        }

        @Test
        @DisplayName("存储源参数为空时拒绝")
        void nullParam_shouldReject() {
            BizException ex = assertThrows(BizException.class,
                    () -> service.testConnection(StorageTypeEnum.LOCAL, null));

            assertEquals(ErrorCode.BIZ_BAD_REQUEST.getCode(), ex.getCode());
        }

        @Test
        @DisplayName("不支持连接探测的令牌型存储源提示保存后验证，不建立临时连接")
        void probeUnsupported_shouldReject() {
            AbstractBaseFileService<?> tokenService = mock(AbstractBaseFileService.class,
                    withSettings().extraInterfaces(RefreshTokenService.class));
            when(((RefreshTokenService) tokenService).supportsConnectionProbe()).thenReturn(false);
            ReflectionTestUtils.setField(StorageSourceContext.class, "storageTypeEnumFileServiceMap",
                    Map.of(StorageTypeEnum.WEBDAV, tokenService));

            BizException ex = assertThrows(BizException.class,
                    () -> service.testConnection(StorageTypeEnum.WEBDAV, allParam()));

            assertTrue(ex.getMessage().contains(StorageTypeEnum.WEBDAV.getDescription()));
            verifyNoInteractions(storageSourceConfigService);
            assertTrue(LISTED_PATHS.isEmpty());
        }

    }

    @Nested
    @DisplayName("testConnection")
    class TestConnectionTest {

        @Test
        @DisplayName("列出根目录成功时返回成功，使用负数临时存储源 ID，并销毁临时服务")
        void success_shouldListRootAndDestroy() {
            stubConfigList(StorageTypeEnum.LOCAL, "ok");

            TestStorageConnectionResult result = service.testConnection(StorageTypeEnum.LOCAL, allParam());

            assertTrue(result.isSuccess());
            assertEquals("连接成功", result.getMessage());
            assertTrue(result.getCostMs() >= 0);
            assertEquals(List.of("/"), LISTED_PATHS);
            assertEquals(1, DESTROYED.get());
            assertFalse(StorageContextFlag.CONNECTION_PROBE.isActive());
            ArgumentCaptor<Integer> idCaptor = ArgumentCaptor.forClass(Integer.class);
            verify(storageSourceConfigService).storageSourceAllParamToConfigList(
                    idCaptor.capture(), eq(StorageTypeEnum.LOCAL), any());
            assertTrue(idCaptor.getValue() < 0);
        }

        @Test
        @DisplayName("每次连接测试使用不同的临时存储源 ID")
        void eachCall_shouldUseDistinctTempId() {
            stubConfigList(StorageTypeEnum.LOCAL, "ok");

            service.testConnection(StorageTypeEnum.LOCAL, allParam());
            service.testConnection(StorageTypeEnum.LOCAL, allParam());

            ArgumentCaptor<Integer> idCaptor = ArgumentCaptor.forClass(Integer.class);
            verify(storageSourceConfigService, org.mockito.Mockito.times(2))
                    .storageSourceAllParamToConfigList(idCaptor.capture(), eq(StorageTypeEnum.LOCAL), any());
            assertTrue(!idCaptor.getAllValues().get(0).equals(idCaptor.getAllValues().get(1)));
        }

        @Test
        @DisplayName("初始化失败时返回失败原因，仍销毁临时服务并清除探测标记")
        void initFailure_shouldReturnFailureAndCleanUp() {
            stubConfigList(StorageTypeEnum.LOCAL, "init-fail");

            TestStorageConnectionResult result = service.testConnection(StorageTypeEnum.LOCAL, allParam());

            assertFalse(result.isSuccess());
            assertEquals("init boom", result.getMessage());
            assertEquals(1, DESTROYED.get());
            assertFalse(StorageContextFlag.CONNECTION_PROBE.isActive());
        }

        @Test
        @DisplayName("列目录失败时取最深层原因，如连接超时")
        void listFailure_shouldReportRootCause() {
            stubConfigList(StorageTypeEnum.LOCAL, "timeout");

            TestStorageConnectionResult result = service.testConnection(StorageTypeEnum.LOCAL, allParam());

            assertFalse(result.isSuccess());
            assertEquals("connect timed out", result.getMessage());
            assertEquals(1, DESTROYED.get());
        }

        @Test
        @DisplayName("失败原因超过 200 字符时截断")
        void longReason_shouldBeTruncated() {
            stubConfigList(StorageTypeEnum.LOCAL, "long");

            TestStorageConnectionResult result = service.testConnection(StorageTypeEnum.LOCAL, allParam());

            assertEquals("x".repeat(200), result.getMessage());
        }

        @Test
        @DisplayName("异常没有消息时用异常类名作为失败原因")
        void blankReason_shouldUseClassName() {
            stubConfigList(StorageTypeEnum.LOCAL, "blank");

            TestStorageConnectionResult result = service.testConnection(StorageTypeEnum.LOCAL, allParam());

            assertEquals("IllegalStateException", result.getMessage());
        }

        @Test
        @DisplayName("参数转换失败也按连接失败返回，不抛出，且不建立连接")
        void conversionFailure_shouldReturnFailure() {
            when(storageSourceConfigService.storageSourceAllParamToConfigList(anyInt(), eq(StorageTypeEnum.LOCAL), any()))
                    .thenThrow(new BizException(ErrorCode.BIZ_BAD_REQUEST, "必填项缺失"));

            TestStorageConnectionResult result = service.testConnection(StorageTypeEnum.LOCAL, allParam());

            assertFalse(result.isSuccess());
            assertTrue(result.getMessage().contains("必填项缺失"));
            assertTrue(LISTED_PATHS.isEmpty());
            assertEquals(0, DESTROYED.get());
        }

        @Test
        @DisplayName("该类型没有注册服务时返回失败")
        void unregisteredType_shouldReturnFailure() {
            ReflectionTestUtils.setField(StorageSourceContext.class, "storageTypeEnumFileServiceMap", Map.of());
            when(storageSourceConfigService.storageSourceAllParamToConfigList(anyInt(), eq(StorageTypeEnum.LOCAL), any()))
                    .thenReturn(new ArrayList<>());

            TestStorageConnectionResult result = service.testConnection(StorageTypeEnum.LOCAL, allParam());

            assertFalse(result.isSuccess());
            assertTrue(LISTED_PATHS.isEmpty());
        }

    }

    @Nested
    @DisplayName("编辑时回填令牌")
    class ForEditTest {

        private AbstractBaseFileService<?> registerTokenService(int storageId) {
            AbstractBaseFileService<?> tokenService = mock(AbstractBaseFileService.class,
                    withSettings().extraInterfaces(RefreshTokenService.class));
            StorageSourceContextTestSupport.register("saved", storageId, tokenService);
            return tokenService;
        }

        private StorageSourceConfig dbConfig(String name, String value) {
            StorageSourceConfig config = new StorageSourceConfig();
            config.setName(name);
            config.setValue(value);
            return config;
        }

        @Test
        @DisplayName("令牌型存储源刷新后用库中最新令牌覆盖表单值")
        void tokenService_shouldOverrideFormTokens() {
            AbstractBaseFileService<?> tokenService = registerTokenService(9);
            when(storageSourceConfigService.selectStorageConfigByStorageId(9)).thenReturn(List.of(
                    dbConfig(StorageConfigConstant.ACCESS_TOKEN_KEY, "new-access"),
                    dbConfig(StorageConfigConstant.REFRESH_TOKEN_KEY, "new-refresh"),
                    dbConfig(StorageConfigConstant.REFRESH_TOKEN_EXPIRED_AT_KEY, "1700000000"),
                    dbConfig("endPoint", "ignored")));
            stubConfigList(StorageTypeEnum.LOCAL, "ok");
            StorageSourceAllParamDTO param = allParam();
            param.setAccessToken("stale-access");
            param.setRefreshToken("stale-refresh");
            param.setRefreshTokenExpiredAt(1);

            TestStorageConnectionResult result = service.testConnectionForEdit(9, StorageTypeEnum.LOCAL, param);

            assertTrue(result.isSuccess());
            verify((RefreshTokenService) tokenService).ensureFreshTokenInfo(eq(9), any());
            assertEquals("new-access", param.getAccessToken());
            assertEquals("new-refresh", param.getRefreshToken());
            assertEquals(1700000000, param.getRefreshTokenExpiredAt());
            assertNull(param.getFilePath());
        }

        @Test
        @DisplayName("库中令牌过期时间为空时回填为空")
        void nullExpiredAt_shouldClearFormValue() {
            registerTokenService(9);
            when(storageSourceConfigService.selectStorageConfigByStorageId(9)).thenReturn(List.of(
                    dbConfig(StorageConfigConstant.REFRESH_TOKEN_EXPIRED_AT_KEY, null)));
            stubConfigList(StorageTypeEnum.LOCAL, "ok");
            StorageSourceAllParamDTO param = allParam();
            param.setRefreshTokenExpiredAt(5);

            service.testConnectionForEdit(9, StorageTypeEnum.LOCAL, param);

            assertNull(param.getRefreshTokenExpiredAt());
        }

        @Test
        @DisplayName("非令牌型存储源不读取库中令牌，表单值保持不变")
        void nonTokenService_shouldKeepFormValues() {
            StorageSourceContextTestSupport.register("saved", 9, mock(AbstractBaseFileService.class));
            stubConfigList(StorageTypeEnum.LOCAL, "ok");
            StorageSourceAllParamDTO param = allParam();
            param.setAccessToken("form-access");

            service.testConnectionForEdit(9, StorageTypeEnum.LOCAL, param);

            assertEquals("form-access", param.getAccessToken());
            verify(storageSourceConfigService, never()).selectStorageConfigByStorageId(any());
        }

        @Test
        @DisplayName("演示站点在前置校验中拒绝且不刷新令牌")
        void demoSite_shouldSkipRefreshAndReject() {
            registerTokenService(9);
            when(zFileProperties.isDemoSite()).thenReturn(true);

            assertThrows(BizException.class, () -> service.testConnectionForEdit(9, StorageTypeEnum.LOCAL, allParam()));

            verify(storageSourceConfigService, never()).selectStorageConfigByStorageId(any());
        }

        @Test
        @DisplayName("存储源未初始化时退化为使用表单参数测试")
        void uninitializedStorage_shouldFallBackToFormParams() {
            stubConfigList(StorageTypeEnum.LOCAL, "ok");

            assertTrue(service.testConnectionForEdit(404, StorageTypeEnum.LOCAL, allParam()).isSuccess());
        }

        @Test
        @DisplayName("刷新令牌失败时仍使用表单参数继续测试")
        void refreshFailure_shouldFallBackToFormParams() {
            AbstractBaseFileService<?> tokenService = registerTokenService(9);
            when(((RefreshTokenService) tokenService).ensureFreshTokenInfo(eq(9), any()))
                    .thenThrow(new IllegalStateException("refresh failed"));
            stubConfigList(StorageTypeEnum.LOCAL, "ok");
            StorageSourceAllParamDTO param = allParam();
            param.setAccessToken("form-access");

            assertTrue(service.testConnectionForEdit(9, StorageTypeEnum.LOCAL, param).isSuccess());

            assertEquals("form-access", param.getAccessToken());
        }

    }

    @Nested
    @DisplayName("browsePath")
    class BrowsePathTest {

        @TempDir
        private Path baseDir;

        private FileItemResult item(String name, String path, FileTypeEnum type) {
            FileItemResult item = new FileItemResult();
            item.setName(name);
            item.setPath(path);
            item.setType(type);
            item.setUrl("https://download.example.com" + path + name);
            return item;
        }

        @Test
        @DisplayName("只返回文件夹并裁剪为路径项，不带下载地址")
        void shouldReturnFoldersOnly() {
            LISTING.add(item("docs", "/data", FileTypeEnum.FOLDER));
            LISTING.add(item("a.txt", "/data", FileTypeEnum.FILE));
            LISTING.add(item("img", "/data", FileTypeEnum.FOLDER));
            stubConfigList(StorageTypeEnum.WEBDAV, "ok");

            List<StoragePathItemResult> result = service.browsePath(StorageTypeEnum.WEBDAV, allParam(), "/data");

            assertEquals(2, result.size());
            assertEquals("docs", result.get(0).getName());
            assertEquals("/data", result.get(0).getPath());
            assertEquals("/data/docs", result.get(0).getFullPath());
            assertEquals(FileTypeEnum.FOLDER, result.get(0).getType());
            assertEquals("img", result.get(1).getName());
            assertEquals(List.of("/data"), LISTED_PATHS);
            assertEquals(1, DESTROYED.get());
        }

        @ParameterizedTest
        @NullAndEmptySource
        @DisplayName("路径为空时浏览根目录")
        void blankPath_shouldBrowseRoot(String path) {
            stubConfigList(StorageTypeEnum.WEBDAV, "ok");

            service.browsePath(StorageTypeEnum.WEBDAV, allParam(), path);

            assertEquals(List.of("/"), LISTED_PATHS);
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"relative/dir", "/srv"})
        @DisplayName("远程存储转换参数前把表单基路径设为根目录，未填写或相对路径也能浏览")
        void shouldResetBasePathBeforeConversion(String formPath) {
            StorageSourceAllParamDTO param = allParam();
            param.setFilePath(formPath);
            param.setBasePath(formPath);
            List<String> convertedRoots = new ArrayList<>();
            when(storageSourceConfigService.storageSourceAllParamToConfigList(anyInt(), eq(StorageTypeEnum.WEBDAV), any()))
                    .thenAnswer(invocation -> {
                        StorageSourceAllParamDTO converted = invocation.getArgument(2);
                        convertedRoots.add(converted.getFilePath());
                        convertedRoots.add(converted.getBasePath());
                        return endpointConfig("ok");
                    });

            service.browsePath(StorageTypeEnum.WEBDAV, param, "/x");

            assertEquals(List.of("/", "/"), convertedRoots);
            assertEquals(List.of("/x"), LISTED_PATHS);
        }

        @Test
        @DisplayName("路径含穿越片段时在建立连接前拒绝")
        void pathTraversal_shouldRejectBeforeConnecting() {
            assertThrows(RuntimeException.class,
                    () -> service.browsePath(StorageTypeEnum.WEBDAV, allParam(), "/a/../../etc"));

            verifyNoInteractions(storageSourceConfigService);
            assertTrue(LISTED_PATHS.isEmpty());
        }

        @Test
        @DisplayName("浏览失败时抛出初始化异常，消息带最深层原因")
        void listFailure_shouldThrowInitError() {
            stubConfigList(StorageTypeEnum.WEBDAV, "timeout");

            BizException ex = assertThrows(BizException.class,
                    () -> service.browsePath(StorageTypeEnum.WEBDAV, allParam(), "/"));

            assertEquals(ErrorCode.BIZ_STORAGE_INIT_ERROR.getCode(), ex.getCode());
            assertEquals("浏览失败: connect timed out", ex.getMessage());
            assertEquals(1, DESTROYED.get());
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"relative/dir", "/srv"})
        @DisplayName("本地配置浏览使用实际目录，返回绝对路径且不受表单基路径影响")
        void localBrowse_shouldReturnPhysicalDirectories(String formPath) throws IOException {
            Path folder = Files.createDirectory(baseDir.resolve("资料 docs"));
            Files.createFile(baseDir.resolve("file.txt"));
            StorageSourceAllParamDTO param = allParam();
            param.setFilePath(formPath);

            List<StoragePathItemResult> result = service.browsePath(StorageTypeEnum.LOCAL, param, baseDir.toString());

            assertEquals(1, result.size());
            assertEquals("资料 docs", result.getFirst().getName());
            assertEquals(baseDir.toString().replace(java.io.File.separatorChar, '/'), result.getFirst().getPath());
            assertEquals(folder.toString().replace(java.io.File.separatorChar, '/'), result.getFirst().getFullPath());
            assertEquals(FileTypeEnum.FOLDER, result.getFirst().getType());
            verifyNoInteractions(storageSourceConfigService);
        }

        @Test
        @DisplayName("本地存储源可以浏览已填文件路径的上级目录")
        void localParentOfFilePath_shouldBrowse() throws IOException {
            Path folder = Files.createDirectory(baseDir.resolve("storage"));
            StorageSourceAllParamDTO param = allParam();
            param.setFilePath(folder.toString());

            List<StoragePathItemResult> result = service.browsePath(StorageTypeEnum.LOCAL, param, baseDir.toString());

            assertEquals(List.of("storage"), result.stream().map(StoragePathItemResult::getName).toList());
            verifyNoInteractions(storageSourceConfigService);
        }

        @Test
        @DisplayName("本地目录不存在时保留原始文件系统错误")
        void localMissingPath_shouldRetainCause() {
            BizException error = assertThrows(BizException.class,
                    () -> service.browsePath(StorageTypeEnum.LOCAL, allParam(), baseDir.resolve("missing").toString()));

            assertEquals(ErrorCode.BIZ_STORAGE_INIT_ERROR.getCode(), error.getCode());
            assertInstanceOf(NoSuchFileException.class, error.getCause());
        }

        @ParameterizedTest
        @ValueSource(strings = {"relative/path", "C:relative"})
        @DisplayName("本地目录浏览拒绝相对路径")
        void localRelativePath_shouldReject(String path) {
            BizException error = assertThrows(BizException.class,
                    () -> service.browsePath(StorageTypeEnum.LOCAL, allParam(), path));

            assertEquals(ErrorCode.BIZ_BAD_REQUEST.getCode(), error.getCode());
            verifyNoInteractions(storageSourceConfigService);
        }

        @Test
        @DisplayName("编辑浏览在存储源未初始化时退化为表单参数浏览")
        void forEdit_uninitializedStorage_shouldStillBrowse() {
            LISTING.add(item("docs", "/", FileTypeEnum.FOLDER));
            stubConfigList(StorageTypeEnum.WEBDAV, "ok");

            List<StoragePathItemResult> result = service.browsePathForEdit(404, StorageTypeEnum.WEBDAV, allParam(), "/");

            assertEquals(1, result.size());
        }

    }

    @Nested
    @DisplayName("probeWebdavCopyCapability")
    class ProbeWebdavTest {

        @Test
        @DisplayName("非 WebDAV 类型拒绝")
        void nonWebdav_shouldReject() {
            BizException ex = assertThrows(BizException.class,
                    () -> service.probeWebdavCopyCapability(StorageTypeEnum.LOCAL, allParam()));

            assertEquals(ErrorCode.BIZ_BAD_REQUEST.getCode(), ex.getCode());
            verifyNoInteractions(storageSourceConfigService);
        }

        @Test
        @DisplayName("服务类型不是 WebDAV 实现时返回失败结果，清理视为成功并销毁临时服务")
        void wrongServiceType_shouldReturnFailureResult() {
            stubConfigList(StorageTypeEnum.WEBDAV, "ok");

            WebdavCopyCapabilityResult result = service.probeWebdavCopyCapability(StorageTypeEnum.WEBDAV, allParam());

            assertFalse(result.isSuccess());
            assertTrue(result.isCleanupSuccess());
            assertEquals("探测失败: WebDAV 存储源 Service 类型不匹配", result.getMessage());
            assertTrue(result.getCostMs() >= 0);
            assertEquals(1, DESTROYED.get());
        }

        @Test
        @DisplayName("参数转换失败时返回失败结果而不抛出")
        void conversionFailure_shouldReturnFailureResult() {
            when(storageSourceConfigService.storageSourceAllParamToConfigList(anyInt(), eq(StorageTypeEnum.WEBDAV), any()))
                    .thenThrow(new BizException(ErrorCode.BIZ_BAD_REQUEST, "地址缺失"));

            WebdavCopyCapabilityResult result = service.probeWebdavCopyCapability(StorageTypeEnum.WEBDAV, allParam());

            assertFalse(result.isSuccess());
            assertTrue(result.getMessage().startsWith("探测失败: "));
            assertTrue(result.getMessage().contains("地址缺失"));
        }

        @Test
        @DisplayName("编辑探测在非 WebDAV 类型时同样拒绝")
        void forEdit_nonWebdav_shouldReject() {
            assertThrows(BizException.class,
                    () -> service.probeWebdavCopyCapabilityForEdit(404, StorageTypeEnum.LOCAL, allParam()));
        }

    }

    @Nested
    @DisplayName("detectFilenameEncoding")
    class DetectFilenameEncodingTest {

        @Test
        @DisplayName("不支持文件名编码检测的存储源类型拒绝，不转换参数")
        void unsupportedType_shouldReject() {
            BizException ex = assertThrows(BizException.class,
                    () -> service.detectFilenameEncoding(StorageTypeEnum.WEBDAV, allParam()));

            assertEquals(ErrorCode.BIZ_BAD_REQUEST.getCode(), ex.getCode());
            verifyNoInteractions(storageSourceConfigService);
        }

        @Test
        @DisplayName("检测抛出异常时返回带原因的失败结果，并销毁临时服务")
        void detectionFailure_shouldReturnFailureResult() {
            stubConfigList(StorageTypeEnum.FTP, "detect-fail");

            FilenameEncodingDetectResult result = service.detectFilenameEncoding(StorageTypeEnum.FTP, allParam());

            assertFalse(result.isSuccess());
            assertEquals("检测失败: 530 Login incorrect", result.getMessage());
            assertTrue(result.getCandidates().isEmpty());
            assertEquals(1, DESTROYED.get());
        }

        @Test
        @DisplayName("参数转换失败时返回失败结果而不抛出")
        void conversionFailure_shouldReturnFailureResult() {
            when(storageSourceConfigService.storageSourceAllParamToConfigList(anyInt(), eq(StorageTypeEnum.FTP), any()))
                    .thenThrow(new BizException(ErrorCode.BIZ_BAD_REQUEST, "域名或 IP 不能为空"));

            FilenameEncodingDetectResult result = service.detectFilenameEncoding(StorageTypeEnum.FTP, allParam());

            assertFalse(result.isSuccess());
            assertTrue(result.getMessage().contains("域名或 IP 不能为空"), result.getMessage());
        }

    }

    public static class StubParam implements IStorageParam {

        @StorageParamItem(order = 1, key = "endPoint", name = "接入点", group = StorageParamItem.GROUP_CONNECTION)
        private String endPoint;

    }

    public abstract static class StubBase<P extends IStorageParam> extends AbstractBaseFileService<P> {

        @Override
        public void init() {
            if ("init-fail".equals(endPoint())) {
                throw new IllegalStateException("init boom");
            }
        }

        private String endPoint() {
            return ((StubParam) param).endPoint;
        }

        @Override
        public void destroy() {
            DESTROYED.incrementAndGet();
        }

        @Override
        public StorageSourceMetadata getStorageSourceMetadata() {
            return new StorageSourceMetadata();
        }

        @Override
        public List<FileItemResult> fileList(String folderPath) throws Exception {
            LISTED_PATHS.add(folderPath);
            switch (endPoint()) {
                case "timeout" -> throw new IOException("outer", new SocketTimeoutException("connect timed out"));
                case "long" -> throw new IllegalStateException("x".repeat(300));
                case "blank" -> throw new IllegalStateException();
                default -> {
                    return new ArrayList<>(LISTING);
                }
            }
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

    }

    @Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
    public static class LocalStub extends StubBase<StubParam> {

        @Override
        public StorageTypeEnum getStorageTypeEnum() {
            return StorageTypeEnum.LOCAL;
        }

    }

    @Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
    public static class FtpTypeStub extends StubBase<StubParam> implements FilenameEncodingDetectable {

        @Override
        public StorageTypeEnum getStorageTypeEnum() {
            return StorageTypeEnum.FTP;
        }

        @Override
        public FilenameEncodingDetectResult detectFilenameEncoding() throws IOException {
            if ("detect-fail".equals(((StubParam) param).endPoint)) {
                throw new IOException("530 Login incorrect");
            }
            return new FilenameEncodingDetectResult();
        }

    }

    @Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
    public static class WebdavTypeStub extends StubBase<StubParam> {

        @Override
        public StorageTypeEnum getStorageTypeEnum() {
            return StorageTypeEnum.WEBDAV;
        }

    }

}