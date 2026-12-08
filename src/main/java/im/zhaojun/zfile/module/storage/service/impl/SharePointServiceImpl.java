package im.zhaojun.zfile.module.storage.service.impl;

import im.zhaojun.zfile.module.storage.model.enums.MicrosoftCloudEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.SharePointParam;
import im.zhaojun.zfile.module.storage.service.base.AbstractSharePointServiceBase;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Service;

/**
 * @author zhaojun
 */
@Service
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class SharePointServiceImpl extends AbstractSharePointServiceBase<SharePointParam> {

    @Override
    public StorageTypeEnum getStorageTypeEnum() {
        return StorageTypeEnum.SHAREPOINT_DRIVE;
    }

    @Override
    protected MicrosoftCloudEnum getCloud() {
        return MicrosoftCloudEnum.GLOBAL;
    }

}