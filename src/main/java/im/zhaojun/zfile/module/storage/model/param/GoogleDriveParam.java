package im.zhaojun.zfile.module.storage.model.param;

import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.enums.StorageParamItemAnnoEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageParamTypeEnum;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

/**
 * Google Drive 初始化参数
 *
 * @author zhaojun
 */
@Getter
@ToString
public class GoogleDriveParam extends RestClientParam {

    @StorageParamItem(name = "clientId", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_OAUTH_APP,
            defaultValue = "${zfile.gd.clientId}", order = 1, description = "<font color=\"red\">默认 API 仅用作示例，因审核原因，目前不可用，请自行申请 API</font>", link = "https://docs.zfile.vip/advanced#google-drive-api", linkName = "自定义 API 文档")
    private String clientId;

    @StorageParamItem(name = "SecretKey", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_OAUTH_APP,
            defaultValue = "${zfile.gd.clientSecret}", order = 2)
    private String clientSecret;

    @StorageParamItem(name = "回调地址", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_OAUTH_APP,
            description = "自建应用也可使用推荐的本地回调地址，请在应用中登记完全相同的重定向 URI。已有自定义回调地址可继续使用。", defaultValue = "${zfile.gd.redirectUri}", order = 3)
    private String redirectUri;

    @Setter
    @StorageParamItem(name = "访问令牌", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_OAUTH_TOKEN,
            order = 4)
    private String accessToken;

    @Setter
    @StorageParamItem(name = "刷新令牌", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_OAUTH_TOKEN,
            order = 5)
    private String refreshToken;

    @StorageParamItem(name = "刷新令牌到期时间戳(秒)", group = StorageParamItem.GROUP_CONNECTION, hidden = true, required = false)
    private Integer refreshTokenExpiredAt;

    @StorageParamItem(name = "共享云端硬盘", group = StorageParamItem.GROUP_PATH, order = 6, required = false, description = "Google 共享云端硬盘（团队盘）的 ID，留空则访问个人「我的云端硬盘」")
    private String driveId;

    @StorageParamItem(name = "显示与我共享", group = StorageParamItem.GROUP_PATH, order = 7,
            required = false, defaultValue = "false", type = StorageParamTypeEnum.SWITCH,
            condition = "driveId==",
            description = "开启后在存储源根目录显示「与我共享」虚拟目录。该目录仅支持读取，且仅对根路径为 /、未选择共享云端硬盘的用户生效。")
    private boolean enableSharedWithMe;

    @StorageParamItem(name = "基路径", group = StorageParamItem.GROUP_PATH, defaultValue = "/", order = 8, description = "基路径表示该存储源哪个目录在 ZFile 中作为根目录，如： '/'，'/文件夹1'")
    private String basePath;

    @StorageParamItem(name = "加速域名", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_DOWNLOAD_ACCEL,
            required = false, description = "可使用 cf worker index 程序的链接，会使用 cf 中转下载，教程自行查询. 不填写则使用服务器中转下载.")
    private String domain;

    @StorageParamItem(name = "代理上传", group = StorageParamItem.GROUP_PROXY, hidden = true, defaultValue = "true",
            onlyOverwrite = {StorageParamItemAnnoEnum.NAME, StorageParamItemAnnoEnum.HIDDEN, StorageParamItemAnnoEnum.DEFAULT_VALUE})
    private boolean enableProxyUpload;

    @StorageParamItem(name = "代理下载", group = StorageParamItem.GROUP_PROXY, hidden = true, defaultValue = "true",
            onlyOverwrite = {StorageParamItemAnnoEnum.NAME, StorageParamItemAnnoEnum.HIDDEN, StorageParamItemAnnoEnum.DEFAULT_VALUE})
    private boolean enableProxyDownload;

}