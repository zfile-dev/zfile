package im.zhaojun.zfile.module.storage.service;

import tools.jackson.databind.json.JsonMapper;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.context.StorageSourceContext;
import im.zhaojun.zfile.module.storage.extension.NoopStorageParamDefCustomizer;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceAllParamDTO;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.IStorageParam;
import im.zhaojun.zfile.module.storage.model.param.FtpParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.impl.FtpServiceImpl;
import im.zhaojun.zfile.module.storage.service.impl.HuaweiServiceImpl;
import im.zhaojun.zfile.module.storage.service.impl.QiniuServiceImpl;
import im.zhaojun.zfile.module.storage.service.impl.S3ServiceImpl;
import im.zhaojun.zfile.testutil.SpringUtilTestSupport;
import im.zhaojun.zfile.testutil.StorageSourceContextTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

/**
 * {@link StorageSourceConfigService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("StorageSourceConfigService 单元测试")
class StorageSourceConfigServiceTest {

    @Mock
    private StorageSourceConfigQueryService storageSourceConfigQueryService;

    @InjectMocks
    private StorageSourceConfigService storageSourceConfigService;

    private Object originalStorageTypeEnumFileServiceMap;

    private Object previousBeanFactory;

    @BeforeEach
    void setUp() {
        previousBeanFactory = SpringUtilTestSupport.install(new NoopStorageParamDefCustomizer());
    }

    @AfterEach
    void tearDown() {
        SpringUtilTestSupport.restore(previousBeanFactory);
        if (originalStorageTypeEnumFileServiceMap != null) {
            setStaticField("storageTypeEnumFileServiceMap", originalStorageTypeEnumFileServiceMap);
            originalStorageTypeEnumFileServiceMap = null;
        }
    }

    @Nested
    @DisplayName("查询与转换")
    class QueryAndConvertTest {

        @ParameterizedTest
        @CsvSource({
                "HUAWEI,,false", "HUAWEI,false,false", "HUAWEI,true,true",
                "QINIU,,false", "QINIU,false,false", "QINIU,true,true",
                "S3,,true", "S3,false,false", "S3,true,true"
        })
        @DisplayName("分块编码开关保存时保留显式选择，省略时使用对应存储类型默认值")
        void saveChunkedEncoding(StorageTypeEnum type, String value, String expected) throws Exception {
            try (var ignored = StorageSourceContextTestSupport.useStorageTypes(
                    new HuaweiServiceImpl(), new QiniuServiceImpl(), new S3ServiceImpl())) {
                String json = "{\"accessKey\":\"test-ak\",\"secretKey\":\"test-sk\","
                        + "\"bucketName\":\"bucket\",\"endPoint\":\"http://localhost\",\"region\":\"test\",\"pathStyle\":\"path-style\""
                        + (value == null ? "" : ",\"chunkedEncodingEnabled\":" + value) + "}";
                StorageSourceAllParamDTO input = JsonMapper.builderWithJackson2Defaults().build().readValue(json, StorageSourceAllParamDTO.class);

                List<StorageSourceConfig> configs = storageSourceConfigService.storageSourceAllParamToConfigList(7, type, input);

                StorageSourceConfig saved = configs.stream()
                        .filter(config -> "chunkedEncodingEnabled".equals(config.getName())).findFirst().orElseThrow();
                assertEquals(expected, saved.getValue());
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {FtpParam.PROTOCOL_FTP, FtpParam.PROTOCOL_FTPS_EXPLICIT, FtpParam.PROTOCOL_FTPS_IMPLICIT})
        @DisplayName("FTP 连接协议应可保存并回填初始化参数")
        void storageSourceAllParamToConfigList_shouldPreserveFtpProtocol(String protocol) {
            backupStorageTypeEnumFileServiceMap();
            FtpServiceImpl service = new FtpServiceImpl();
            setStaticField("storageTypeEnumFileServiceMap", Map.of(StorageTypeEnum.FTP, service));
            StorageSourceAllParamDTO allParam = new StorageSourceAllParamDTO();
            allParam.setHost("localhost");
            allParam.setPort("2121");
            allParam.setFtpProtocol(protocol);

            List<StorageSourceConfig> configs = storageSourceConfigService.storageSourceAllParamToConfigList(
                    7, StorageTypeEnum.FTP, allParam);

            StorageSourceConfig protocolConfig = configs.stream()
                    .filter(config -> "ftpProtocol".equals(config.getName())).findFirst().orElseThrow();
            assertEquals(protocol, protocolConfig.getValue());
            assertEquals(7, protocolConfig.getStorageId());
            FtpParam param = ReflectionTestUtils.invokeMethod(StorageSourceContext.class, "getInitParam", service, configs);
            assertEquals(protocol, param.getFtpProtocol());
        }

        @Test
        @DisplayName("未配置连接协议的历史 FTP 存储源应使用普通 FTP")
        void getInitParam_shouldUseFtpForExistingStorage() throws Exception {
            FtpParam param = ReflectionTestUtils.invokeMethod(StorageSourceContext.class, "getInitParam",
                    new FtpServiceImpl(), List.of());

            assertEquals(FtpParam.PROTOCOL_FTP, param.getFtpProtocol());
            StorageSourceAllParamDTO allParam = JsonMapper.builderWithJackson2Defaults().build().readValue("{}", StorageSourceAllParamDTO.class);
            assertEquals(FtpParam.PROTOCOL_FTP, allParam.getFtpProtocol());
        }

        @Test
        @DisplayName("FTP 动态表单应包含三种连接协议及默认值")
        void storageSourceParamList_shouldExposeFtpProtocols() {
            backupStorageTypeEnumFileServiceMap();
            setStaticField("storageTypeEnumFileServiceMap", Map.of(StorageTypeEnum.FTP, new FtpServiceImpl()));

            var protocol = StorageSourceContext.getStorageSourceParamListByType(StorageTypeEnum.FTP).stream()
                    .filter(param -> "ftpProtocol".equals(param.getKey())).findFirst().orElseThrow();

            assertEquals("ftp", protocol.getDefaultValue());
            assertEquals(List.of("ftp", "ftpsExplicit", "ftpsImplicit"),
                    protocol.getOptions().stream().map(option -> option.getValue()).toList());
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"ftps", "FTPS", "ftp ", "unknown"})
        @DisplayName("显式提交无效 FTP 连接协议应拒绝保存")
        void storageSourceAllParamToConfigList_shouldRejectInvalidFtpProtocol(String protocol) {
            StorageSourceAllParamDTO allParam = new StorageSourceAllParamDTO();
            allParam.setFtpProtocol(protocol);

            BizException exception = assertThrows(BizException.class,
                    () -> storageSourceConfigService.storageSourceAllParamToConfigList(7, StorageTypeEnum.FTP, allParam));

            assertEquals(ErrorCode.BIZ_BAD_REQUEST.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("应返回指定名称的参数配置")
        void findByStorageIdAndName_shouldReturnMatchedConfig() {
            StorageSourceConfig endPointConfig = createStorageSourceConfig("endPoint", "接入点", "https://oss.example.com");
            StorageSourceConfig bucketConfig = createStorageSourceConfig("bucketName", "Bucket", "demo-bucket");
            when(storageSourceConfigQueryService.selectStorageConfigByStorageId(1))
                    .thenReturn(List.of(endPointConfig, bucketConfig));

            StorageSourceConfig result = storageSourceConfigService.findByStorageIdAndName(1, "bucketName");

            assertSame(bucketConfig, result);
        }

        @Test
        @DisplayName("应正确将全部参数转换为配置列表")
        void storageSourceAllParamToConfigList_shouldConvertAllParamCorrectly() {
            backupStorageTypeEnumFileServiceMap();
            setStaticField("storageTypeEnumFileServiceMap", Map.of(StorageTypeEnum.LOCAL, new StubStorageFileService()));
            StorageSourceAllParamDTO storageSourceAllParamDTO = new StorageSourceAllParamDTO();
            storageSourceAllParamDTO.setEndPoint("https://oss.example.com");
            storageSourceAllParamDTO.setFtpProtocol("unused");

            List<StorageSourceConfig> result = storageSourceConfigService.storageSourceAllParamToConfigList(
                    1, StorageTypeEnum.LOCAL, storageSourceAllParamDTO);

            assertEquals(2, result.size());
            assertEquals("endPoint", result.get(0).getName());
            assertEquals("https://oss.example.com", result.get(0).getValue());
            assertEquals("接入点", result.get(0).getTitle());
            assertEquals(StorageTypeEnum.LOCAL, result.get(0).getType());
            assertEquals(1, result.get(0).getStorageId());

            assertEquals("bucketName", result.get(1).getName());
            assertEquals("default-bucket", result.get(1).getValue());
            assertEquals("Bucket", result.get(1).getTitle());
        }

    }

    private StorageSourceConfig createStorageSourceConfig(String name, String title, String value) {
        StorageSourceConfig storageSourceConfig = new StorageSourceConfig();
        storageSourceConfig.setStorageId(1);
        storageSourceConfig.setName(name);
        storageSourceConfig.setTitle(title);
        storageSourceConfig.setValue(value);
        storageSourceConfig.setType(StorageTypeEnum.LOCAL);
        return storageSourceConfig;
    }

    private void backupStorageTypeEnumFileServiceMap() {
        if (originalStorageTypeEnumFileServiceMap == null) {
            originalStorageTypeEnumFileServiceMap = getStaticField("storageTypeEnumFileServiceMap");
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

    private static class StubStorageFileService extends AbstractBaseFileService<StubStorageParam> {

        StubStorageFileService() {
            this.param = new StubStorageParam();
        }

        @Override
        public void init() {
        }

        @Override
        public StorageSourceMetadata getStorageSourceMetadata() {
            return new StorageSourceMetadata();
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

    }

    private static class StubStorageParam implements IStorageParam {

        @StorageParamItem(order = 1, key = "endPoint", name = "接入点", group = StorageParamItem.GROUP_CONNECTION)
        private String endPoint;

        @StorageParamItem(order = 2, key = "bucketName", name = "Bucket", group = StorageParamItem.GROUP_PATH, required = false, defaultValue = "default-bucket")
        private String bucketName;

    }

}