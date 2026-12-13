package im.zhaojun.zfile.module.storage.model.param;

import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.enums.StorageParamItemAnnoEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageParamTypeEnum;
import lombok.Getter;

@Getter
public class OptionalProxyTransferParam extends ProxyTransferParam {

    @StorageParamItem(name = "代理上传", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_PROXY_UPLOAD,
            defaultValue = "false", type = StorageParamTypeEnum.SWITCH, description = "文件经服务器上传到存储源，会占用服务器带宽。", order = 100)
    private boolean enableProxyUpload;

    @StorageParamItem(name = "代理上传速度限制", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_PROXY_UPLOAD,
            condition = "enableProxyUpload==true", order = 101,
            onlyOverwrite = {StorageParamItemAnnoEnum.NAME, StorageParamItemAnnoEnum.CONDITION,
                    StorageParamItemAnnoEnum.ORDER, StorageParamItemAnnoEnum.GROUP, StorageParamItemAnnoEnum.SUB_GROUP})
    private Integer proxyUploadLimitSpeed;

    @StorageParamItem(name = "代理下载", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_PROXY_DOWNLOAD,
            condition = "domain==", defaultValue = "false", type = StorageParamTypeEnum.SWITCH, description = "文件经服务器中转下载，会占用服务器带宽。", order = 102)
    private boolean enableProxyDownload;

    @StorageParamItem(name = "代理下载生成签名链接", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_PROXY_DOWNLOAD,
            condition = "enableProxyDownload==true", order = 103,
            onlyOverwrite = {StorageParamItemAnnoEnum.NAME, StorageParamItemAnnoEnum.CONDITION,
                    StorageParamItemAnnoEnum.ORDER, StorageParamItemAnnoEnum.GROUP, StorageParamItemAnnoEnum.SUB_GROUP})
    private boolean proxyPrivate;

    @StorageParamItem(name = "代理下载签名有效期", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_PROXY_DOWNLOAD,
            condition = "proxyPrivate==true", order = 104,
            onlyOverwrite = {StorageParamItemAnnoEnum.NAME, StorageParamItemAnnoEnum.CONDITION,
                    StorageParamItemAnnoEnum.ORDER, StorageParamItemAnnoEnum.GROUP, StorageParamItemAnnoEnum.SUB_GROUP})
    private Integer proxyTokenTime;

    @StorageParamItem(name = "代理下载速度限制", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_PROXY_DOWNLOAD,
            condition = "enableProxyDownload==true", order = 105,
            onlyOverwrite = {StorageParamItemAnnoEnum.NAME, StorageParamItemAnnoEnum.CONDITION,
                    StorageParamItemAnnoEnum.ORDER, StorageParamItemAnnoEnum.GROUP, StorageParamItemAnnoEnum.SUB_GROUP})
    private Integer proxyLimitSpeed;

    @StorageParamItem(name = "代理下载链接强制下载", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_PROXY_DOWNLOAD,
            condition = "enableProxyDownload==true", order = 106,
            onlyOverwrite = {StorageParamItemAnnoEnum.NAME, StorageParamItemAnnoEnum.CONDITION,
                    StorageParamItemAnnoEnum.ORDER, StorageParamItemAnnoEnum.GROUP, StorageParamItemAnnoEnum.SUB_GROUP})
    private boolean proxyLinkForceDownload;

    /**
     * 关闭后代理下载不向上游转发 Range，始终返回完整内容。
     */
    @StorageParamItem(name = "代理下载允许多线程下载", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_PROXY_DOWNLOAD,
            condition = "enableProxyDownload==true", type = StorageParamTypeEnum.SWITCH, defaultValue = "true",
            description = "关闭后也无法断点续传。", order = 107)
    private boolean enableRange;

}