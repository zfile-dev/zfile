package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import org.springframework.stereotype.Service;

/**
 * 代理上传限速解析器，用户配置优先，未配置时继承存储源默认限速。
 *
 * @author zhaojun
 */
@Service
public class ProxyUploadLimitResolver extends AbstractProxyLimitResolver {

    @Override
    protected Integer getUserLimitSpeed(UserStorageSource userStorageSource) {
        return userStorageSource.getProxyUploadLimitSpeed();
    }

}