package im.zhaojun.zfile.module.storage.service.impl;

import cn.hutool.core.convert.Convert;
import cn.hutool.extra.spring.SpringUtil;
import im.zhaojun.zfile.core.net.rest.throttle.TransferRateLimiter;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.TencentParam;
import im.zhaojun.zfile.module.storage.service.base.AbstractS3BaseFileService;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.awscore.AwsRequestOverrideConfiguration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;

import java.util.function.Consumer;

/**
 * @author zhaojun
 */
@Service
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class TencentServiceImpl extends AbstractS3BaseFileService<TencentParam> {

    @Override
    public void init() {
        initS3Clients(Region.of("cos"), false);
        setUploadCors();
    }

    @Override
    public Consumer<GetObjectRequest.Builder> processGeneratePresignedUrlRequest() {
        return builder -> {
            Integer limitSpeed = SpringUtil.getBean(TransferRateLimiter.class).resolveLimit(param::getLimitSpeed);
            if (limitSpeed != null) {
                builder.overrideConfiguration(AwsRequestOverrideConfiguration
                        .builder()
                        .putHeader("x-cos-traffic-limit", Convert.toStr(limitSpeed * 1024 * 8))
                        .build());
            }
        };
    }

    @Override
    public StorageTypeEnum getStorageTypeEnum() {
        return StorageTypeEnum.TENCENT;
    }

}