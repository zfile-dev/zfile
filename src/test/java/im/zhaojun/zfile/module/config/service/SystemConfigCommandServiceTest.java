package im.zhaojun.zfile.module.config.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.module.config.event.SystemConfigChange;
import im.zhaojun.zfile.module.config.event.SystemConfigUpdatedEvent;
import im.zhaojun.zfile.module.config.mapper.SystemConfigMapper;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.model.entity.SystemConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

/**
 * {@link SystemConfigCommandService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("SystemConfigCommandService 单元测试")
class SystemConfigCommandServiceTest {

    @Mock
    private SystemConfigLoader systemConfigLoader;

    @Mock
    private SystemConfigMapper systemConfigMapper;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @InjectMocks
    private SystemConfigCommandService systemConfigCommandService;

    @Nested
    @DisplayName("updateSystemConfig")
    class UpdateSystemConfigTest {

        @Test
        @DisplayName("配置变更构建失败时不写库也不发布更新事件")
        void updateSystemConfig_buildChangesFails_shouldNotWrite() {
            SystemConfigDTO systemConfigDTO = new SystemConfigDTO();
            Map<String, SystemConfig> systemConfigMapInDb = Map.of();
            when(systemConfigLoader.loadSystemConfigMap()).thenReturn(systemConfigMapInDb);
            when(systemConfigLoader.buildChanges(systemConfigDTO, systemConfigMapInDb))
                    .thenThrow(new SystemException(ErrorCode.SYSTEM_ERROR.getCode(), "系统配置表缺少待保存字段: siteName"));

            assertThrows(SystemException.class, () -> systemConfigCommandService.updateSystemConfig(systemConfigDTO));

            verifyNoInteractions(systemConfigMapper, applicationEventPublisher);
        }

        @Test
        @DisplayName("存在变更时应更新数据库并发布提交后事件")
        void updateSystemConfig_hasChanges_publishUpdatedEvent() {
            SystemConfigDTO systemConfigDTO = new SystemConfigDTO();
            Map<String, SystemConfig> systemConfigMapInDb = Map.of("siteName", createSystemConfig(1, "siteName", "旧站点名"));

            SystemConfig originalSystemConfig = createSystemConfig(1, "siteName", "旧站点名");
            SystemConfig newSystemConfig = createSystemConfig(1, "siteName", "新站点名");
            SystemConfigChange systemConfigChange = new SystemConfigChange(originalSystemConfig, newSystemConfig);

            when(systemConfigLoader.loadSystemConfigMap()).thenReturn(systemConfigMapInDb);
            when(systemConfigLoader.buildChanges(systemConfigDTO, systemConfigMapInDb)).thenReturn(List.of(systemConfigChange));

            systemConfigCommandService.updateSystemConfig(systemConfigDTO);

            verify(systemConfigMapper).updateById(newSystemConfig);

            ArgumentCaptor<SystemConfigUpdatedEvent> eventArgumentCaptor = ArgumentCaptor.forClass(SystemConfigUpdatedEvent.class);
            verify(applicationEventPublisher).publishEvent(eventArgumentCaptor.capture());
            assertEquals(List.of(systemConfigChange), eventArgumentCaptor.getValue().getChanges());
        }

        @Test
        @DisplayName("没有变更时不应更新数据库或发布事件")
        void updateSystemConfig_noChanges_skipUpdate() {
            SystemConfigDTO systemConfigDTO = new SystemConfigDTO();
            Map<String, SystemConfig> systemConfigMapInDb = Collections.emptyMap();

            when(systemConfigLoader.loadSystemConfigMap()).thenReturn(systemConfigMapInDb);
            when(systemConfigLoader.buildChanges(systemConfigDTO, systemConfigMapInDb)).thenReturn(Collections.emptyList());

            systemConfigCommandService.updateSystemConfig(systemConfigDTO);

            verifyNoInteractions(systemConfigMapper, applicationEventPublisher);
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

}