package im.zhaojun.zfile.module.storage.model.param;

import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.model.enums.StorageParamTypeEnum;
import lombok.Getter;

/**
 * 代理上传下载参数
 *
 * @author zhaojun
 */
@Getter
public class ProxyTransferParam implements IStorageParam {

    @StorageParamItem(name = "下载加速域名", group = StorageParamItem.GROUP_CONNECTION, required = false, description = "如配置加速域名，则会使用你指定的域名+文件路径生成下载链接，不写则默认使用服务器中转下载(除非你知道你在做什么，不然一般不用填写该值).", order = 10)
    private String domain;

    @StorageParamItem(name = "生成签名链接", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_DOWNLOAD_SETTINGS,
            condition = "domain==", type = StorageParamTypeEnum.SWITCH, defaultValue = "true", description = "代理下载会生成带签名的链接, 如不想对外开放直链, 可以防止被当做直链使用（强烈建议启用）.", order = 20)
    private boolean proxyPrivate;

    @StorageParamItem(name = "下载签名有效期", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_DOWNLOAD_SETTINGS,
            condition = "proxyPrivate==true", required = false, defaultValue = "1800", description = "用于下载签名的有效期, 单位为秒, 如不配置则默认为 1800 秒.", order = 30)
    private Integer proxyTokenTime;

    @StorageParamItem(name = "下载速度限制", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_DOWNLOAD_SETTINGS,
            condition = "domain==", required = false, description = "代理下载的默认速度，单位 KB/s；不填写或小于等于 0 表示不限速。用户单独配置限速或不限速时覆盖此值，允许高于默认值。多线程下载按单线程限速。", order = 40)
    private Integer proxyLimitSpeed;

    @StorageParamItem(name = "上传速度限制", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_UPLOAD_SETTINGS,
            required = false, description = "代理上传的默认速度，单位 KB/s；不填写或小于等于 0 表示不限速。用户单独配置限速或不限速时覆盖此值，允许高于默认值。", order = 50)
    private Integer proxyUploadLimitSpeed;

    @StorageParamItem(name = "下载链接强制下载", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_DOWNLOAD_SETTINGS,
            condition = "domain==", type = StorageParamTypeEnum.SWITCH, defaultValue = "true", description = "关闭则使用浏览器默认行为，启用则强制下载", order = 60)
    private boolean proxyLinkForceDownload;

}