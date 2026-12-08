package im.zhaojun.zfile.module.onlyoffice.service;

import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.onlyoffice.model.OnlyOfficeCallback;
import im.zhaojun.zfile.module.onlyoffice.model.OnlyOfficeFile;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;

/**
 * OnlyOffice 文档历史在编辑回调中的记录方式。{@link #isEnabled} 返回 false 时，回调按一次性会话保存且不调用其他方法。
 *
 * @author zhaojun
 */
public interface OnlyOfficeHistoryRecorder {

    /**
     * 当前请求是否启用文档历史。
     *
     * @param   systemConfig
     *          系统配置快照
     * @return  启用时返回 true
     */
    boolean isEnabled(SystemConfigDTO systemConfig);

    /**
     * 保存回调内容并记录历史版本，调用方已持有该文件的回调锁。
     *
     * @param   file
     *          OnlyOffice 文件信息
     * @param   callback
     *          已验签的回调数据
     * @param   fileService
     *          代理流式存储源服务
     * @param   onlyOfficeUrl
     *          配置的 Document Server 地址
     * @throws  Exception
     *          下载地址被拒绝或访问失败时抛出 {@link java.io.IOException} 或 {@link java.net.URISyntaxException}，
     *          其他失败原样抛出
     */
    void saveWithHistory(OnlyOfficeFile file, OnlyOfficeCallback callback,
                         AbstractProxyTransferService<?> fileService, String onlyOfficeUrl) throws Exception;

    /**
     * 记录保存失败回调（status=3/7），会话 key 保留供续编或重试。
     *
     * @param   callback
     *          已验签的回调数据
     */
    void recordFailedCallback(OnlyOfficeCallback callback);

}