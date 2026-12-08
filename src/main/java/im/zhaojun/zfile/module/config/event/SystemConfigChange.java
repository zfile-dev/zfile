package im.zhaojun.zfile.module.config.event;

import im.zhaojun.zfile.module.config.model.entity.SystemConfig;

/**
 * 系统配置变更项，保存变更前后的配置值。
 *
 * @param   originalSystemConfig
 *          原始配置
 *
 * @param   newSystemConfig
 *          更新后的配置
 *
 * @author zhaojun
 */
public record SystemConfigChange(SystemConfig originalSystemConfig, SystemConfig newSystemConfig) {
}