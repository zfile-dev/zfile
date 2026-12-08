package im.zhaojun.zfile.module.storage.model.param;

import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.enums.StorageParamItemAnnoEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageParamTypeEnum;
import lombok.Getter;

@Getter
public class Open115Param extends RestClientParam {

    /** 上一次被 115 确认为终态失效的刷新令牌指纹，驱动重建时仍可识别同一份旧凭证。 */
    private String rejectedRefreshTokenFingerprint;

    @StorageParamItem(name = "AppID", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_OAUTH_APP,
            description = "也可自行去 https://open.115.com 申请", defaultValue = "${zfile.open115.appId}", order = 1)
    private String clientId;

    @StorageParamItem(name = "访问令牌", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_OAUTH_TOKEN,
            order = 2)
    private String accessToken;

    @StorageParamItem(name = "刷新令牌", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_OAUTH_TOKEN,
            order = 3)
    private String refreshToken;

    @StorageParamItem(name = "接口请求速率(秒)", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_ACCESS_CONTROL,
            order = 3, defaultValue = "1", type = StorageParamTypeEnum.NUMBER, description = "表示每秒最多允许几个请求，<font color='#e6a23c'>建议最多为 1，过高可能会被风控。且 115 网盘严禁共享使用，多 IP 下载也可能会导致风控/封号，详见：</font><a class='link' target='_blank' href='https://www.yuque.com/115yun/open/vq62qwp8ia2efoli'>https://www.yuque.com/115yun/open/vq62qwp8ia2efoli</a>")
    private Double qps;

    @StorageParamItem(name = "刷新令牌到期时间戳(秒)", group = StorageParamItem.GROUP_CONNECTION, hidden = true, required = false)
    private Integer refreshTokenExpiredAt;

    @StorageParamItem(name = "基路径", group = StorageParamItem.GROUP_PATH, defaultValue = "/", description = "基路径表示该存储源哪个目录在 ZFile 中作为根目录，如： '/'，'/文件夹1'", order = 6)
    private String basePath;

    // 115 上传需要服务端落临时文件后调用开放 API，浏览器无法直传。
    @StorageParamItem(name = "代理上传", group = StorageParamItem.GROUP_PROXY, hidden = true, defaultValue = "true",
            onlyOverwrite = {StorageParamItemAnnoEnum.NAME, StorageParamItemAnnoEnum.HIDDEN, StorageParamItemAnnoEnum.DEFAULT_VALUE})
    private boolean enableProxyUpload;

    @StorageParamItem(group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_DOWNLOAD_ACCEL,
            onlyOverwrite = { StorageParamItemAnnoEnum.SUB_GROUP })
    private String domain;

}