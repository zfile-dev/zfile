package im.zhaojun.zfile.module.storage.tus;

import im.zhaojun.zfile.module.config.event.SystemConfigChangedEvent;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import jakarta.annotation.Resource;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * tus 相关配置变更时刷新服务，并在启动时初始化。
 *
 * @author zhaojun
 */
@Component
public class TusConfigModifyHandler {

    @Resource
    private TusUploadServiceManager tusUploadServiceManager;

    @Resource
    private SystemConfigService systemConfigService;

    /**
     * 启动时初始化 tus 服务
     */
    @EventListener(ApplicationReadyEvent.class)
    public void init() {
        SystemConfigDTO config = systemConfigService.getSystemConfig();
        tusUploadServiceManager.refresh(
                config.getTusStoragePath(),
                config.getTusUploadExpiration(),
                config.getTusMaxUploadSize());
    }

    /**
     * 监听系统配置变更事件，刷新 tus 服务
     */
    @EventListener(SystemConfigChangedEvent.class)
    public void onConfigChanged(SystemConfigChangedEvent event) {
        SystemConfigDTO config = event.getSystemConfigDTO();
        tusUploadServiceManager.refresh(
                config.getTusStoragePath(),
                config.getTusUploadExpiration(),
                config.getTusMaxUploadSize());
    }

}