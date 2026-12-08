package im.zhaojun.zfile.module.storage.tus;

import im.zhaojun.zfile.module.config.event.SystemConfigChangedEvent;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link TusConfigModifyHandler} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("TusConfigModifyHandler 单元测试")
class TusConfigModifyHandlerTest {

    @Mock
    private TusUploadServiceManager tusUploadServiceManager;

    @Mock
    private SystemConfigService systemConfigService;

    @InjectMocks
    private TusConfigModifyHandler tusConfigModifyHandler;

    @Nested
    @DisplayName("onConfigChanged")
    class OnConfigChangedTest {

        @Test
        @DisplayName("系统配置变更后应按最新配置刷新 tus 服务")
        void onConfigChanged_shouldRefreshTusServiceWithLatestConfig() {
            SystemConfigDTO systemConfigDTO = createTusConfig();

            tusConfigModifyHandler.onConfigChanged(new SystemConfigChangedEvent(this, systemConfigDTO));

            verify(tusUploadServiceManager).refresh(
                    systemConfigDTO.getTusStoragePath(),
                    systemConfigDTO.getTusUploadExpiration(),
                    systemConfigDTO.getTusMaxUploadSize());
        }

    }

    @Nested
    @DisplayName("init")
    class InitTest {

        @Test
        @DisplayName("启动时应按当前配置初始化 tus 服务")
        void init_shouldRefreshTusServiceWithCurrentConfig() {
            SystemConfigDTO systemConfigDTO = createTusConfig();
            when(systemConfigService.getSystemConfig()).thenReturn(systemConfigDTO);

            tusConfigModifyHandler.init();

            verify(tusUploadServiceManager).refresh(
                    systemConfigDTO.getTusStoragePath(),
                    systemConfigDTO.getTusUploadExpiration(),
                    systemConfigDTO.getTusMaxUploadSize());
        }

    }

    private SystemConfigDTO createTusConfig() {
        SystemConfigDTO systemConfigDTO = new SystemConfigDTO();
        systemConfigDTO.setTusStoragePath("/tmp/zfile-tus");
        systemConfigDTO.setTusUploadExpiration(3000L);
        systemConfigDTO.setTusMaxUploadSize(4096L);
        return systemConfigDTO;
    }

}