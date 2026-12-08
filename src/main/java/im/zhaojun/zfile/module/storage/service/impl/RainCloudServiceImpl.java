package im.zhaojun.zfile.module.storage.service.impl;

import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.RainCloudParam;
import im.zhaojun.zfile.module.storage.service.base.AbstractS3BaseFileService;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.regions.Region;

/**
 * 雨云对象存储。
 */
@Service
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class RainCloudServiceImpl extends AbstractS3BaseFileService<RainCloudParam> {

    /**
     * 使用存储源参数初始化客户端与上传、下载签名器。
     */
    @Override
    public void init() {
        Region region = Region.of(param.getRegion());
        boolean pathStyle = "path-style".equals(param.getPathStyle());
        initS3Clients(region, pathStyle);
        initDomainDownloadPresigner(region, pathStyle);

        setUploadCors();
    }

    @Override
    public StorageTypeEnum getStorageTypeEnum() {
        return StorageTypeEnum.RAIN_CLOUD;
    }

}