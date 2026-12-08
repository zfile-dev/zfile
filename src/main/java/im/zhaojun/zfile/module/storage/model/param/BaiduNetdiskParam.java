package im.zhaojun.zfile.module.storage.model.param;

import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.enums.StorageParamItemAnnoEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageParamTypeEnum;
import lombok.Getter;

/**
 * 百度网盘初始化参数.
 *
 * @author zhaojun
 */
@Getter
public class BaiduNetdiskParam extends RestClientParam {

    @StorageParamItem(name = "AppKey", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_OAUTH_APP,
            defaultValue = "${zfile.baidu-netdisk.clientId}",
            description = "已内置默认应用可直接使用；也可前往 <a class='link' target='_blank' href='https://pan.baidu.com/union/console/applist'>https://pan.baidu.com/union/console/applist</a> 控制台创建自有应用后替换，以规避公共应用的接口频控", order = 1)
    private String appKey;

    @StorageParamItem(name = "SecretKey", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_OAUTH_APP,
            type = StorageParamTypeEnum.PASSWORD, defaultValue = "${zfile.baidu-netdisk.clientSecret}",
            description = "已内置默认应用的 SecretKey 可直接使用；如替换为自有应用，与 AppKey 同处应用详情页", order = 2)
    private String secretKey;

    @StorageParamItem(name = "访问令牌", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_OAUTH_TOKEN,
            order = 4)
    private String accessToken;

    @StorageParamItem(name = "刷新令牌", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_OAUTH_TOKEN,
            order = 5)
    private String refreshToken;

    @StorageParamItem(name = "接口请求速率(秒)", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_ACCESS_CONTROL,
            order = 6, defaultValue = "2", type = StorageParamTypeEnum.NUMBER,
            description = "表示每秒最多允许几个请求，过高可能命中百度开放平台接口频控(errno 31034)，未通过上线审核的应用频控更严格")
    private Double qps;

    @StorageParamItem(name = "刷新令牌到期时间戳(秒)", group = StorageParamItem.GROUP_CONNECTION, hidden = true, required = false)
    private Integer refreshTokenExpiredAt;

    @StorageParamItem(name = "基路径", group = StorageParamItem.GROUP_PATH, defaultValue = "/", description = "基路径表示该存储源哪个目录在 ZFile 中作为根目录，如： '/'，'/文件夹1'。第三方应用通常仅拥有 '/apps/{应用名称}' 目录权限", order = 7)
    private String basePath;

    @StorageParamItem(name = "代理上传", group = StorageParamItem.GROUP_PROXY, hidden = true, defaultValue = "true",
            onlyOverwrite = {StorageParamItemAnnoEnum.NAME, StorageParamItemAnnoEnum.HIDDEN, StorageParamItemAnnoEnum.DEFAULT_VALUE})
    private boolean enableProxyUpload;

    @StorageParamItem(name = "代理下载", group = StorageParamItem.GROUP_PROXY, hidden = true, defaultValue = "true",
            onlyOverwrite = {StorageParamItemAnnoEnum.NAME, StorageParamItemAnnoEnum.HIDDEN, StorageParamItemAnnoEnum.DEFAULT_VALUE})
    private boolean enableProxyDownload;

    @StorageParamItem(name = "加速域名", group = StorageParamItem.GROUP_CONNECTION, ignoreInput = true)
    private String domain;

}