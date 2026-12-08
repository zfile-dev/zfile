package im.zhaojun.zfile.module.onlyoffice.service;

import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.onlyoffice.model.OnlyOfficeCallback;
import im.zhaojun.zfile.module.onlyoffice.model.OnlyOfficeFile;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import org.springframework.stereotype.Component;

/**
 * 不记录文档历史的默认实现，没有其他 {@link OnlyOfficeHistoryRecorder} 时生效。
 *
 * @author zhaojun
 */
@Component
public class DisabledOnlyOfficeHistoryRecorder implements OnlyOfficeHistoryRecorder {

    @Override
    public boolean isEnabled(SystemConfigDTO systemConfig) {
        return false;
    }

    @Override
    public void saveWithHistory(OnlyOfficeFile file, OnlyOfficeCallback callback,
                                AbstractProxyTransferService<?> fileService, String onlyOfficeUrl) {
        throw new IllegalStateException("文档历史未启用");
    }

    @Override
    public void recordFailedCallback(OnlyOfficeCallback callback) {
        throw new IllegalStateException("文档历史未启用");
    }

}