package im.zhaojun.zfile.module.config.event;

import im.zhaojun.zfile.module.config.model.entity.SystemConfig;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 系统配置提交后的运行时副作用处理链。
 *
 * @author zhaojun
 */
@Component
@RequiredArgsConstructor
public class SystemConfigRuntimeModifyHandlerChain {

    private final List<ISystemConfigRuntimeModifyHandler> handlers;

    /**
     * 依次执行匹配到的运行时副作用处理器。
     *
     * @param   changes
     *          系统配置变更项列表
     */
    public void execute(List<SystemConfigChange> changes) {
        for (SystemConfigChange change : changes) {
            SystemConfig originalSystemConfig = change.originalSystemConfig();
            handlers.stream()
                    .filter(handler -> handler.matches(originalSystemConfig.getName()))
                    .forEach(handler -> handler.modify(change));
        }
    }

}