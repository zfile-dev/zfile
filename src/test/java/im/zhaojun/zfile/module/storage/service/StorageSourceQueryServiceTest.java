package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.module.storage.model.dto.StorageSourceAllParamDTO;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("存储源查询服务")
class StorageSourceQueryServiceTest {

    private final StorageSourceQueryService service = new StorageSourceQueryService();

    @Nested
    @DisplayName("强制代理配置回显")
    class MandatoryProxyConfig {

        @ParameterizedTest
        @EnumSource(value = StorageTypeEnum.class, names = {"GOOGLE_DRIVE", "BAIDU_NETDISK"})
        @DisplayName("Google Drive 和百度网盘强制启用代理上传和下载")
        void normalizeMandatoryProxyConfig_uploadAndDownload(StorageTypeEnum type) {
            StorageSourceAllParamDTO param = new StorageSourceAllParamDTO();

            service.normalizeMandatoryProxyConfig(type, param);

            assertTrue(param.isEnableProxyUpload());
            assertTrue(param.isEnableProxyDownload());
        }

        @Test
        @DisplayName("115 强制启用代理上传但保留可选代理下载")
        void normalizeMandatoryProxyConfig_open115() {
            StorageSourceAllParamDTO param = new StorageSourceAllParamDTO();

            service.normalizeMandatoryProxyConfig(StorageTypeEnum.OPEN115, param);

            assertTrue(param.isEnableProxyUpload());
            assertFalse(param.isEnableProxyDownload());
        }

        @Test
        @DisplayName("可选代理存储源保持原配置")
        void normalizeMandatoryProxyConfig_optionalProvider() {
            StorageSourceAllParamDTO param = new StorageSourceAllParamDTO();

            service.normalizeMandatoryProxyConfig(StorageTypeEnum.ONE_DRIVE, param);

            assertFalse(param.isEnableProxyUpload());
            assertFalse(param.isEnableProxyDownload());
        }

    }

}