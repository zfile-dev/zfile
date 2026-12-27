package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.biz.InvalidStorageSourceBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.storage.context.StorageSourceContext;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import org.springframework.stereotype.Service;

/**
 * 存储源能力查询服务。
 *
 * @author zhaojun
 */
@Service
public class StorageSourceCapabilityService {

    /** 未初始化时无法判定限速能力，保存其他权限时须保留原有的上下行限速。 */
    public record ProxyLimits(Boolean download, Boolean upload) {

        public void requireSupported(boolean hasDownloadLimit, boolean hasUploadLimit) {
            if (hasDownloadLimit && !Boolean.TRUE.equals(download) || hasUploadLimit && !Boolean.TRUE.equals(upload)) {
                throw new BizException(ErrorCode.BIZ_STORAGE_USER_PERMISSION_PARAM_INVALID, "当前存储源不支持指定的代理限速");
            }
        }

    }

    public ProxyLimits proxyLimits(Integer storageId) {
        try {
            AbstractBaseFileService<?> service = StorageSourceContext.getByStorageId(storageId);
            if (service instanceof AbstractProxyTransferService<?> proxy) {
                return new ProxyLimits(proxy.isProxyDownloadEnabled(), proxy.isProxyUploadEnabled());
            }
            return new ProxyLimits(false, false);
        } catch (InvalidStorageSourceBizException e) {
            return new ProxyLimits(null, null);
        }
    }

}