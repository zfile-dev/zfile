package im.zhaojun.zfile.module.storage.model.param;

import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.annotation.StorageParamSelectOption;
import im.zhaojun.zfile.module.storage.enums.StorageParamItemAnnoEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageParamTypeEnum;
import lombok.Getter;

/**
 * SMB 存储初始化参数
 *
 * @author zhaojun
 */
@Getter
public class SmbParam extends ProxyTransferParam {

    public static final String AUTH_TYPE_PASSWORD = "password";

    public static final String AUTH_TYPE_GUEST = "guest";

    public static final String AUTH_TYPE_ANONYMOUS = "anonymous";

    @StorageParamItem(name = "域名或 IP", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_SERVER_ADDR,
            order = 1)
    private String host;

    @StorageParamItem(name = "端口", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_SERVER_ADDR,
            defaultValue = "445", order = 2)
    private int port;

    @StorageParamItem(name = "共享名", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_SERVER_ADDR,
            description = "服务器上共享文件夹的名称，不含斜杠，如 public。共享中的子目录请在「基路径」中填写。", order = 3)
    private String shareName;

    @StorageParamItem(name = "认证方式", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_LOGIN_AUTH,
            type = StorageParamTypeEnum.SELECT,
            options = {
                    @StorageParamSelectOption(value = AUTH_TYPE_PASSWORD, label = "账号密码"),
                    @StorageParamSelectOption(value = AUTH_TYPE_GUEST, label = "访客"),
                    @StorageParamSelectOption(value = AUTH_TYPE_ANONYMOUS, label = "匿名")
            },
            defaultValue = AUTH_TYPE_PASSWORD,
            description = "访客以 Guest 身份登录，匿名不携带任何身份；服务器对两者的处理不同，请按服务器设置选择。匿名认证无法签名或加密。",
            order = 4)
    private String authType;

    @StorageParamItem(name = "用户名", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_LOGIN_AUTH,
            condition = "authType==" + AUTH_TYPE_PASSWORD, required = false, order = 5)
    private String username;

    @StorageParamItem(name = "密码", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_LOGIN_AUTH,
            condition = "authType==" + AUTH_TYPE_PASSWORD, required = false, order = 6)
    private String password;

    @StorageParamItem(name = "域 / 工作组", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_LOGIN_AUTH,
            condition = "authType==" + AUTH_TYPE_PASSWORD, required = false,
            description = "使用域账号时填写域名；本地账号通常留空。", order = 7)
    private String authDomain;

    @StorageParamItem(name = "基路径", group = StorageParamItem.GROUP_PATH, defaultValue = "/", description = "基路径表示共享中哪个目录在 ZFile 中作为根目录，如： '/'，'/文件夹1'", order = 8)
    private String basePath;

    @StorageParamItem(name = "要求签名", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_TRANSPORT_SECURITY,
            type = StorageParamTypeEnum.SWITCH, defaultValue = "false",
            description = "启用后服务器不签名时拒绝连接，防止数据在传输中被篡改。", order = 9)
    private boolean requireSigning;

    @StorageParamItem(name = "要求加密", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_TRANSPORT_SECURITY,
            type = StorageParamTypeEnum.SWITCH, defaultValue = "false",
            description = "启用后要求加密传输数据（需 SMB 3.0 及以上），服务器无法加密时拒绝连接。", order = 10)
    private boolean requireEncryption;

    @StorageParamItem(group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_DOWNLOAD_SETTINGS,
            onlyOverwrite = { StorageParamItemAnnoEnum.GROUP, StorageParamItemAnnoEnum.SUB_GROUP })
    private String domain;

}