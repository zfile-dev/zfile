package im.zhaojun.zfile.module.config.service;

import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.model.result.FrontSiteConfigResult;
import im.zhaojun.zfile.module.storage.service.StorageSourceLicensePolicy;
import im.zhaojun.zfile.module.user.service.UserLicensePolicy;
import org.springframework.stereotype.Component;

/**
 * 站点设置默认实现，没有其他 {@link SiteConfigCustomizer} 时生效，下发开源版默认资源上限。
 *
 * @author zhaojun
 */
@Component
public class DefaultSiteConfigCustomizer implements SiteConfigCustomizer {

    @Override
    public void beforeSiteSettingUpdate(SystemConfigDTO update) {
    }

    @Override
    public void customizeFrontSiteConfig(FrontSiteConfigResult result) {
        result.setLicenseMaxUsers(UserLicensePolicy.FREE_MAX_USERS);
        result.setLicenseMaxStorages(StorageSourceLicensePolicy.FREE_MAX_STORAGES);
    }

}