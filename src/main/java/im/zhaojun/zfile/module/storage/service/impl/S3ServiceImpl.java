package im.zhaojun.zfile.module.storage.service.impl;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.driver.StoragePath;
import im.zhaojun.zfile.module.storage.driver.s3.BitifulMove;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.S3Param;
import im.zhaojun.zfile.module.storage.service.base.AbstractS3BaseFileService;
import im.zhaojun.zfile.module.storage.service.upload.UploadConflictStrategyContext;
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

    private boolean isBitiful() {
        return StringUtils.isNotBlank(param.getEndPoint()) && BitifulMove.matches(resolveEndpointWithScheme());
    }

    @Override
    public StorageSourceMetadata getStorageSourceMetadata() {
        StorageSourceMetadata metadata = super.getStorageSourceMetadata();
        if (isBitiful()) {
            metadata.setSupportRenameFolder(true);
            metadata.setSupportMoveFolder(true);
        }
        return metadata;
    }

    @Override
    protected boolean relocate(StoragePath source, StoragePath target, String visibleSource, String operation) {
        if (!isBitiful()) {
            return super.relocate(source, target, visibleSource, operation);
        }
        new BitifulMove(s3ClientNew, param.getBucketName()).moveFile(driver().objectKey(source),
                driver().objectKey(target), null, UploadConflictStrategyContext.requiresConditionalCreate());
        return true;
    }

    @Override
    public boolean renameFolder(String path, String name, String newName) {
        return moveFolder(path, name, path, newName);
    }

    @Override
    public boolean moveFolder(String path, String name, String targetPath, String targetName) {
        if (!isBitiful()) {
            return super.moveFolder(path, name, targetPath, targetName);
        }
        String accessRoot = getCurrentUserBasePath();
        StoragePath source = StoragePath.resolve(accessRoot, StringUtils.concat(path, name, "/"));
        StoragePath target = StoragePath.resolve(accessRoot, StringUtils.concat(targetPath, targetName, "/"));
        new BitifulMove(s3ClientNew, param.getBucketName()).moveFolder(driver().objectKey(source), driver().objectKey(target));
        return true;
    }

    @Override
    public StorageTypeEnum getStorageTypeEnum() {
        return StorageTypeEnum.S3;
    }

}