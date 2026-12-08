package im.zhaojun.zfile.module.config.event;

import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import lombok.Getter;
import org.springframework.context.ApplicationEvent;

/**
 * 系统配置变更事件，用于通知需要完整配置信息的监听器。
 *
 * @author zhaojun
 */
@Getter
public class SystemConfigChangedEvent extends ApplicationEvent {

    private final SystemConfigDTO systemConfigDTO;

    public SystemConfigChangedEvent(Object source, SystemConfigDTO systemConfigDTO) {
        super(source);
        this.systemConfigDTO = systemConfigDTO;
    }

}