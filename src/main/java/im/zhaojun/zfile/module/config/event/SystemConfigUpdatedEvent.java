package im.zhaojun.zfile.module.config.event;

import lombok.Getter;
import org.springframework.context.ApplicationEvent;

import java.util.List;

/**
 * 系统配置更新事件，在事务内发布，供事务提交后处理器接力处理。
 *
 * @author zhaojun
 */
@Getter
public class SystemConfigUpdatedEvent extends ApplicationEvent {

    private final List<SystemConfigChange> changes;

    /**
     * 构造系统配置更新事件。
     *
     * @param   source
     *          事件源
     *
     * @param   changes
     *          本次变更项列表
     */
    public SystemConfigUpdatedEvent(Object source, List<SystemConfigChange> changes) {
        super(source);
        this.changes = List.copyOf(changes);
    }

}