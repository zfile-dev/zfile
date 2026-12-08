package im.zhaojun.zfile.module.storage.model.param;

import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.enums.StorageParamItemAnnoEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageParamTypeEnum;
import lombok.Getter;

@Getter
public class OptionalProxyTransferParam extends ProxyTransferParam {

    @StorageParamItem(name = "代理上传", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_PROXY_UPLOAD,
            defaultValue = "false", type = StorageParamTypeEnum.SWITCH, description = "启用该功能后，上传会先上传到服务器，完成后服务器再上传至目标存储源，强依赖服务器带宽大小，请确认必要后开启。", order = 100)
    private boolean enableProxyUpload;

    @StorageParamItem(name = "代理上传速度限制", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_PROXY_UPLOAD,
            condition = "enableProxyUpload==true", required = false, description = "代理上传的默认速度，单位 KB/s；不填写或小于等于 0 表示不限速。用户单独配置限速或不限速时覆盖此值，允许高于默认值。", order = 101)
    private Integer proxyUploadLimitSpeed;

    @StorageParamItem(name = "代理下载", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_PROXY_DOWNLOAD,
            condition = "domain==", defaultValue = "false", type = StorageParamTypeEnum.SWITCH, description = "启用该功能后，下载会先下载到服务器，完成后服务器再下载返回给下载用户，强依赖服务器带宽大小，请确认必要后开启。", order = 102)
    private boolean enableProxyDownload;

    @StorageParamItem(name = "代理下载生成签名链接", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_PROXY_DOWNLOAD,
            condition = "enableProxyDownload==true", onlyOverwrite = { StorageParamItemAnnoEnum.NAME, StorageParamItemAnnoEnum.CONDITION, StorageParamItemAnnoEnum.ORDER, StorageParamItemAnnoEnum.GROUP, StorageParamItemAnnoEnum.SUB_GROUP }, order = 103)
    private boolean proxyPrivate;

    @StorageParamItem(name = "代理下载签名有效期", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_PROXY_DOWNLOAD,
            condition = "proxyPrivate==true", required = false, defaultValue = "1800", description = "用于下载签名的有效期, 单位为秒, 如不配置则默认为 1800 秒.", order = 104)
    private Integer proxyTokenTime;

    @StorageParamItem(name = "代理下载速度限制", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_PROXY_DOWNLOAD,
            condition = "enableProxyDownload==true", required = false, description = "代理下载的默认速度，单位 KB/s；不填写或小于等于 0 表示不限速。用户单独配置限速或不限速时覆盖此值，允许高于默认值。多线程下载按单线程限速。", order = 105)
    private Integer proxyLimitSpeed;

    @StorageParamItem(name = "代理下载链接强制下载", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_PROXY_DOWNLOAD,
            condition = "enableProxyDownload==true", type = StorageParamTypeEnum.SWITCH, defaultValue = "true", description = "控制代理下载时的下载行为：关闭则使用浏览器默认行为，启用则强制下载", order = 106)
    private boolean proxyLinkForceDownload;

    /**
     * 关闭后代理下载不向上游转发 Range，始终返回完整内容。
     */
    @StorageParamItem(name = "代理下载允许多线程下载", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_PROXY_DOWNLOAD,
            condition = "enableProxyDownload==true", type = StorageParamTypeEnum.SWITCH, defaultValue = "true",
            description = "如禁止多线程下载, 同样也会禁止断点续传(因为这两者原理一样).", order = 107)
    private boolean enableRange;

}