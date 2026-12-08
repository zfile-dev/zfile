package im.zhaojun.zfile.module.config.service;

import im.zhaojun.zfile.core.util.CollectionUtils;
import im.zhaojun.zfile.module.config.event.SystemConfigChange;
import im.zhaojun.zfile.module.config.event.SystemConfigUpdatedEvent;
import im.zhaojun.zfile.module.config.mapper.SystemConfigMapper;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.model.entity.SystemConfig;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * 系统配置写入服务，负责事务更新与缓存失效。
 *
 * @author zhaojun
 */
@Slf4j
@Service
@CacheConfig(cacheNames = SystemConfigService.CACHE_NAME)
public class SystemConfigCommandService {

    @Resource
    private SystemConfigLoader systemConfigLoader;

    @Resource
    private SystemConfigMapper systemConfigMapper;

    @Resource
    private ApplicationEventPublisher applicationEventPublisher;

    /**
     * 更新系统配置，并在事务提交后刷新运行时配置。
     *
     * @param   systemConfigDTO
     *          系统配置 DTO
     */
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(allEntries = true)
    public synchronized void updateSystemConfig(SystemConfigDTO systemConfigDTO) {
        Map<String, SystemConfig> systemConfigMapInDb = systemConfigLoader.loadSystemConfigMap();
        List<SystemConfigChange> changes = systemConfigLoader.buildChanges(systemConfigDTO, systemConfigMapInDb);

        if (CollectionUtils.isEmpty(changes)) {
            if (log.isDebugEnabled()) {
                log.debug("系统配置未发生变化，跳过更新。");
            }
            return;
        }

        changes.forEach(change -> systemConfigMapper.updateById(change.newSystemConfig()));

        List<String> changedKeys = changes.stream()
                .map(change -> change.originalSystemConfig().getName())
                .toList();
        log.info("系统配置更新成功，等待事务提交后刷新运行时配置，变更项: {}", changedKeys);

        applicationEventPublisher.publishEvent(new SystemConfigUpdatedEvent(this, changes));
    }

}