package im.zhaojun.zfile.module.storage.model.param;

import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.enums.StorageParamItemAnnoEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageParamTypeEnum;
import lombok.Getter;

@Getter
public class CloudDrive2Param extends ProxyTransferParam {

    @StorageParamItem(name = "CloudDrive2 地址", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_SERVER_ADDR, order = 1,
            description = "填写 ZFile 可访问的服务地址，如 http://127.0.0.1:19798。反向代理需同时支持 gRPC 和文件下载。")
    private String url;

    @StorageParamItem(name = "API 令牌", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_SERVER_ADDR, order = 2, type = StorageParamTypeEnum.PASSWORD,
            description = "在 CloudDrive2 中创建 API 令牌并授予列目录和读取权限，写入和文件管理权限按需开启。无需填写 Bearer 前缀。")
    private String token;

    @StorageParamItem(name = "基路径", group = StorageParamItem.GROUP_PATH, defaultValue = "/", required = false,
            description = "选择 CloudDrive2 中作为存储源根目录的路径，如 /网盘/资料。")
    private String basePath;

    @StorageParamItem(name = "下载加速域名", group = StorageParamItem.GROUP_CONNECTION, ignoreInput = true)
    private String domain;

    @StorageParamItem(name = "直连下载（非中转）", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_DOWNLOAD_SETTINGS, order = 10,
            type = StorageParamTypeEnum.SWITCH, defaultValue = "false",
            description = "开启后，下载或预览文件的用户可以看到 CloudDrive2 的原始 API 令牌，并可绕过 ZFile 使用该令牌的全部权限。仅推荐个人或可信内网使用。")
    private boolean redirectMode;

    @StorageParamItem(name = "CloudDrive2 对外下载地址", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_DOWNLOAD_SETTINGS, order = 11, condition = "redirectMode==true",
            required = false, description = "留空使用上方的 CloudDrive2 地址。请仅填写自己信任且浏览器可访问的服务地址，如 https://drive.example.com，不含路径。")
    private String cloudDrive2PublicUrl;

    @StorageParamItem(group = StorageParamItem.GROUP_PROXY, condition = "redirectMode==false",
            onlyOverwrite = StorageParamItemAnnoEnum.CONDITION)
    private boolean proxyPrivate;

    @StorageParamItem(group = StorageParamItem.GROUP_PROXY, condition = "redirectMode==false&&proxyPrivate==true",
            onlyOverwrite = StorageParamItemAnnoEnum.CONDITION)
    private Integer proxyTokenTime;

    @StorageParamItem(group = StorageParamItem.GROUP_PROXY, condition = "redirectMode==false",
            onlyOverwrite = StorageParamItemAnnoEnum.CONDITION)
    private Integer proxyLimitSpeed;

    @StorageParamItem(group = StorageParamItem.GROUP_PROXY, condition = "redirectMode==false",
            onlyOverwrite = StorageParamItemAnnoEnum.CONDITION)
    private boolean proxyLinkForceDownload;

}