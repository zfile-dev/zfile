package im.zhaojun.zfile.module.storage.service.impl;

import cn.hutool.core.exceptions.ExceptionUtil;
import com.qiniu.common.QiniuException;
import com.qiniu.storage.BucketManager;
import com.qiniu.storage.Configuration;
import com.qiniu.storage.Region;
import com.qiniu.util.Auth;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.driver.StoragePath;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.QiniuParam;
import im.zhaojun.zfile.module.storage.service.base.AbstractS3BaseFileService;
import im.zhaojun.zfile.module.storage.util.ProxyDownloadUrlUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Service;

/**
 * @author zhaojun
 */
@Service
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class QiniuServiceImpl extends AbstractS3BaseFileService<QiniuParam> {

    private BucketManager bucketManager;

    private Auth auth;

    @Override
    public void init() {
        initS3Clients(software.amazon.awssdk.regions.Region.of("kodo"), false);

        Configuration cfg = new Configuration(Region.autoRegion());
        auth = Auth.create(param.getAccessKey(), param.getSecretKey());
        bucketManager = new BucketManager(auth, cfg);

        setUploadCors();
    }

    @Override
    public StorageTypeEnum getStorageTypeEnum() {
        return StorageTypeEnum.QINIU;
    }

    @Override
    public boolean renameFile(String path, String name, String newName) {
        String bucketName = param.getBucketName();

        String root = getCurrentUserBasePath();
        String srcPath = driver().objectKey(StoragePath.resolve(root, StringUtils.concat(path, name)));
        String distPath = driver().objectKey(StoragePath.resolve(root, StringUtils.concat(path, newName)));

        try {
            bucketManager.move(bucketName, srcPath, bucketName, distPath);
            return true;
        } catch (QiniuException e) {
            throw ExceptionUtil.wrapRuntime(e);
        }

    }

    @Override
    public String getDownloadUrl(String pathAndName) {
        if (isProxyDownloadEnabled()) {
            return getProxyDownloadUrl(pathAndName, false);
        }
        String domain = param.getDomain();

        int tokenTime = ProxyDownloadUrlUtils.resolveSignatureSeconds(param.getTokenTime());

        String fullPath = driver().objectKey(new StoragePath(pathAndName));
        // 如果是私有空间, 且指定了加速域名, 则使用 qiniu 的 sdk 获取下载链接
        // (使用 s3 sdk 获取到的下载链接替换自动加速域名后无法访问, 故这里使用 qiniu sdk).
        if (BooleanUtils.isTrue(param.isPrivate()) && StringUtils.isNotEmpty(domain)) {
            String customDomainFullPath = StringUtils.removeDuplicateSlashes(domain + StringUtils.SLASH + StringUtils.encodeAllIgnoreSlashes(fullPath));
            return auth.privateDownloadUrl(customDomainFullPath, tokenTime);
        }

        return super.getDownloadUrl(pathAndName);
    }

}