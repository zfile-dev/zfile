package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import org.springframework.stereotype.Service;

/**
 * 代理下载限速解析器，用户配置优先，未配置时继承存储源默认限速。
 *
 * @author zhaojun
 */
@Service
public class ProxyDownloadLimitResolver extends AbstractProxyLimitResolver {

    /**
     * 判断指定存储源是否存在用户级代理下载限速配置。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @return  是否存在用户级自定义限速配置
     */
    public boolean hasCustomLimitConfig(Integer storageId) {
        if (storageId == null) {
            return false;
        }
        return userStorageSourceService.existsCustomProxyLimitSpeedByStorageId(storageId);
    }

    @Override
    protected Integer getUserLimitSpeed(UserStorageSource userStorageSource) {
        return userStorageSource.getProxyLimitSpeed();
    }

}