package im.zhaojun.zfile.module.storage.context;

import im.zhaojun.zfile.module.storage.model.bo.InitializationInfoBO;
import im.zhaojun.zfile.module.storage.model.dto.StorageSourceInitDTO;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.entity.StorageSourceConfig;
import im.zhaojun.zfile.module.storage.service.StorageSourceConfigService;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.context.annotation.DependsOn;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * @author zhaojun
 */
@Slf4j
@Component
@Order(100)
@DependsOn(value = {"storageSourceService"})
public class StorageSourceInitializer implements ApplicationContextAware {

    @Resource
    private StorageSourceService storageSourceService;

    @Resource
    private StorageSourceConfigService storageSourceConfigService;

    /**
     * 存储源类型 Bean 注册失败时异常上抛使启动失败；单个存储源初始化失败只记录 {@link InitializationInfoBO}，不影响其他存储源。
     */
    @Override
    public void setApplicationContext(ApplicationContext applicationContext) throws BeansException {
        Map<String, AbstractBaseFileService> abstractBaseFileServiceMap = applicationContext.getBeansOfType(AbstractBaseFileService.class);
        StorageSourceContext.load(abstractBaseFileServiceMap);

        List<StorageSource> list = storageSourceService.findAllOrderByOrderNum();
        for (StorageSource storageSource : list) {
            if (!Boolean.TRUE.equals(storageSource.getEnable())) {
                log.info("存储源未启用，跳过初始化, 存储源 id: [{}], 存储源名称: [{}]",
                        storageSource.getId(), storageSource.getName());
                continue;
            }

            try {
                List<StorageSourceConfig> storageSourceConfigList = storageSourceConfigService.selectStorageConfigByStorageId(storageSource.getId());
                StorageSourceInitDTO storageSourceInitDTO = StorageSourceInitDTO.convert(storageSource, storageSourceConfigList);
                StorageSourceContext.init(storageSourceInitDTO);
                log.info("启动时初始化存储源成功, 存储源 id: [{}], 存储源类型: [{}], 存储源名称: [{}]",
                        storageSource.getId(), storageSource.getType().getDescription(), storageSource.getName());
                InitializationInfoBO.putInitializationInfo(storageSource.getId(), InitializationInfoBO.success());
            } catch (Exception e) {
                log.error("启动时初始化存储源失败, 存储源 id: {}, 存储源类型: {}, 存储源名称: {}",
                        storageSource.getId(), storageSource.getType().getDescription(), storageSource.getName(), e);
                String errorMsg = e.getCause() != null ? e.getCause().getMessage() : e.getMessage();
                InitializationInfoBO.putInitializationInfo(storageSource.getId(), InitializationInfoBO.fail(errorMsg));
            }
        }
    }

}