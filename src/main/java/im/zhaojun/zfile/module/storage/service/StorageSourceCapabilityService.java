package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.biz.InvalidStorageSourceBizException;
import im.zhaojun.zfile.module.storage.context.StorageSourceContext;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 存储源能力查询服务。
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class StorageSourceCapabilityService {

    /**
     * 判断指定存储源当前是否可配置用户级代理下载限速。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @return  是否可配置用户级代理下载限速
     */
    public boolean isProxyDownloadLimitConfigurable(Integer storageId) {
        try {
            AbstractBaseFileService<?> service = StorageSourceContext.getByStorageId(storageId);
            if (service instanceof AbstractProxyTransferService<?> proxyTransferService) {
                return proxyTransferService.isProxyDownloadEnabled();
            }
        } catch (InvalidStorageSourceBizException e) {
            log.debug("存储源未初始化，无法配置用户级代理下载限速, storageId: {}", storageId);
        }
        return false;
    }

    /**
     * 判断指定存储源当前是否可配置用户级代理上传限速。
     *
     * @param   storageId
     *          存储源 ID
     *
     * @return  是否可配置用户级代理上传限速
     */
    public boolean isProxyUploadLimitConfigurable(Integer storageId) {
        try {
            AbstractBaseFileService<?> service = StorageSourceContext.getByStorageId(storageId);
            if (service instanceof AbstractProxyTransferService<?> proxyTransferService) {
                return proxyTransferService.isProxyUploadEnabled();
            }
        } catch (InvalidStorageSourceBizException e) {
            log.debug("存储源未初始化，无法配置用户级代理上传限速, storageId: {}", storageId);
        }
        return false;
    }

}