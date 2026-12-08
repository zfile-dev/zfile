package im.zhaojun.zfile.module.storage.model.param;

import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.enums.StorageParamItemAnnoEnum;
import lombok.Getter;

/**
 * 微软云初始化参数
 *
 * @author zhaojun
 */
@Getter
public class MicrosoftDriveParam extends RestClientParam {

    @StorageParamItem(name = "clientId", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_OAUTH_APP,
            defaultValue = "${zfile.onedrive.clientId}", order = 1)
    private String clientId;

    @StorageParamItem(name = "SecretKey", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_OAUTH_APP,
            defaultValue = "${zfile.onedrive.clientSecret}", order = 2)
    private String clientSecret;

    @StorageParamItem(name = "回调地址", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_OAUTH_APP,
            description = "自建应用也可使用推荐的本地回调地址，请在应用中登记完全相同的重定向 URI。已有自定义回调地址可继续使用。", defaultValue = "${zfile.onedrive.redirectUri}", order = 3)
    private String redirectUri;

    @StorageParamItem(name = "访问令牌", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_OAUTH_TOKEN,
            order = 4)
    private String accessToken;

    @StorageParamItem(name = "刷新令牌", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_OAUTH_TOKEN,
            order = 5)
    private String refreshToken;

    @StorageParamItem(name = "刷新令牌到期时间戳(秒)", group = StorageParamItem.GROUP_CONNECTION, hidden = true, required = false)
    private Integer refreshTokenExpiredAt;

    @StorageParamItem(name = "基路径", group = StorageParamItem.GROUP_PATH, defaultValue = "/", order = 6, description = "基路径表示该存储源哪个目录在 ZFile 中作为根目录，如： '/'，'/文件夹1'")
    private String basePath;

    @StorageParamItem(name = "加速域名", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_DOWNLOAD_ACCEL,
            required = false, order = 7, description = "使用自定义反代下载地址时填写，否则请留空。")
    private String proxyDomain;

    /**
     * 父类 {@link ProxyTransferParam} 的 domain 字段。OneDrive 使用 {@link #proxyDomain}，
     * 此字段 ignoreInput，不下发前端也不入库.
     */
    @StorageParamItem(name = "加速域名", group = StorageParamItem.GROUP_CONNECTION, ignoreInput = true)
    private String domain;

    @StorageParamItem(group = StorageParamItem.GROUP_PROXY, condition = "proxyDomain==", onlyOverwrite = {StorageParamItemAnnoEnum.CONDITION, StorageParamItemAnnoEnum.ORDER, StorageParamItemAnnoEnum.GROUP}, order = 101)
    private boolean enableProxyDownload;

}