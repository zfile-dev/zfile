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

    @StorageParamItem(name = "下载加速域名", group = StorageParamItem.GROUP_CONNECTION, required = false, description = "留空由服务器中转，填写后按域名和文件路径生成下载链接。", order = 10)
    private String domain;

    @StorageParamItem(name = "生成签名链接", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_DOWNLOAD_SETTINGS,
            condition = "domain==", type = StorageParamTypeEnum.SWITCH, defaultValue = "true", description = "建议开启，避免代理下载链接被长期复用。", order = 20)
    private boolean proxyPrivate;

    @StorageParamItem(name = "下载签名有效期", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_DOWNLOAD_SETTINGS,
            condition = "proxyPrivate==true", required = false, defaultValue = "1800", description = "单位为秒，留空默认 1800 秒。", order = 30)
    private Integer proxyTokenTime;

    @StorageParamItem(name = "下载速度限制", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_DOWNLOAD_SETTINGS,
            condition = "domain==", required = false, description = "单位为 KB/s，留空或填非正数不限速。用户单独设置的限速优先。多线程下载按每个线程限速。", order = 40)
    private Integer proxyLimitSpeed;

    @StorageParamItem(name = "上传速度限制", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_UPLOAD_SETTINGS,
            required = false, description = "单位为 KB/s，留空或填非正数不限速。用户单独设置的限速优先。", order = 50)
    private Integer proxyUploadLimitSpeed;

    @StorageParamItem(name = "下载链接强制下载", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_DOWNLOAD_SETTINGS,
            condition = "domain==", type = StorageParamTypeEnum.SWITCH, defaultValue = "true", description = "关闭后，允许预览的文件可在浏览器中打开。附件请求仍会下载。", order = 60)
    private boolean proxyLinkForceDownload;

}