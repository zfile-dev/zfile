package im.zhaojun.zfile.module.storage.service.impl;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.S3Param;
import im.zhaojun.zfile.module.storage.service.base.AbstractS3BaseFileService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.regions.Region;

/**
 * @author zhaojun
 */
@Service
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
@Slf4j
public class S3ServiceImpl extends AbstractS3BaseFileService<S3Param> {

    @Override
    public void init() {
        boolean isPathStyle = "path-style".equals(param.getPathStyle());
        if (StringUtils.isNotBlank(param.getDomain()) && !isPathStyle) {
            throw new BizException(ErrorCode.BIZ_S3_DOMAIN_STYLE_ERROR);
        }

        Region region = Region.of(resolveRegion());
        initS3Clients(region, isPathStyle);
        initDomainDownloadPresigner(region, isPathStyle);

        setUploadCors();
    }

    private String resolveRegion() {
        String endPoint = resolveEndpointWithScheme();
        String region = param.getRegion();
        if (StringUtils.isEmpty(region) && StringUtils.isNotEmpty(endPoint)) {
            region = deriveRegionFromEndpoint(endPoint);
            if (region == null) {
                region = "us-east-1";
                log.warn("无法从 endPoint '{}' 中解析 region，使用默认值: {}", endPoint, region);
            } else {
                log.info("未配置 region，按 endPoint '{}' 推导为: {}", endPoint, region);
            }
        }
        return region;
    }

    @Override
    public StorageTypeEnum getStorageTypeEnum() {
        return StorageTypeEnum.S3;
    }

}