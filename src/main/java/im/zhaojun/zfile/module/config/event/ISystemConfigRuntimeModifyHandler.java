package im.zhaojun.zfile.module.config.event;

/**
 * 系统配置提交后的运行时副作用处理器。
 *
 * @author zhaojun
 */
public interface ISystemConfigRuntimeModifyHandler {

    /**
     * 在系统配置提交后执行运行时变更。
     *
     * @param   systemConfigChange
     *          配置变更项
     */
    void modify(SystemConfigChange systemConfigChange);

    /**
     * 判断是否匹配当前处理器。
     *
     * @param   name
     *          配置项名称
     *
     * @return  是否匹配
     */
    boolean matches(String name);

}