package im.zhaojun.zfile.module.storage.model.param;

import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.annotation.impl.EncodingStorageParamSelect;
import im.zhaojun.zfile.module.storage.enums.StorageParamItemAnnoEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageParamTypeEnum;
import lombok.Getter;

/**
 * SFTP 初始化参数
 *
 * @author zhaojun
 */
@Getter
public class SftpParam extends ProxyTransferParam {

    @StorageParamItem(name = "域名或 IP", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_SERVER_ADDR,
            order = 1)
    private String host;

    @StorageParamItem(name = "端口", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_SERVER_ADDR,
            order = 2)
    private int port;

    @StorageParamItem(name = "用户名", group = StorageParamItem.GROUP_CONNECTION, subGroup = StorageParamItem.SUB_GROUP_SERVER_ADDR, required = false, order = 3)
    private String username;

    @StorageParamItem(name = "密码", group = StorageParamItem.GROUP_CONNECTION, subGroup = StorageParamItem.SUB_GROUP_SERVER_ADDR, required = false, order = 4)
    private String password;

    @StorageParamItem(name = "密钥", group = StorageParamItem.GROUP_CONNECTION, subGroup = StorageParamItem.SUB_GROUP_SERVER_ADDR, type = StorageParamTypeEnum.TEXTAREA, required = false, order = 5)
    private String privateKey;

    @StorageParamItem(name = "密钥 passphrase", group = StorageParamItem.GROUP_CONNECTION, subGroup = StorageParamItem.SUB_GROUP_SERVER_ADDR, required = false, order = 6)
    private String passphrase;

    @StorageParamItem(name = "编码格式",
            group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_SERVER_ADDR,
            defaultValue = "UTF-8",
            type = StorageParamTypeEnum.SELECT,
            optionsClass = EncodingStorageParamSelect.class,
            description = "表示文件夹及文件名称的编码格式，不表示文本内容的编码格式.", order = 7)
    private String encoding;

    @StorageParamItem(name = "基路径", group = StorageParamItem.GROUP_PATH, defaultValue = "/", description = "基路径表示该存储源哪个目录在 ZFile 中作为根目录，如： '/'，'/文件夹1'", order = 8)
    private String basePath;

    @StorageParamItem(name = "最大连接数", group = StorageParamItem.GROUP_ADVANCED,
            subGroup = StorageParamItem.SUB_GROUP_DOWNLOAD_SETTINGS,
            defaultValue = "8", description = "要确保你服务器 SSH 的可用连接数大于这个值，不然可能会报错 channel is not opened.", order = 9)
    private Integer maxConnections;

    @StorageParamItem(group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_DOWNLOAD_SETTINGS,
            onlyOverwrite = { StorageParamItemAnnoEnum.GROUP, StorageParamItemAnnoEnum.SUB_GROUP })
    private String domain;

    @StorageParamItem(name = "校验主机密钥", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_TRANSPORT_SECURITY,
            type = StorageParamTypeEnum.SWITCH, defaultValue = "true",
            description = "首次连接成功后记录服务器主机密钥，之后密钥不一致时拒绝连接，防止连接到冒充的服务器。服务器每次重建都会生成新密钥时（如未持久化密钥的 Docker 容器）可关闭。",
            order = 10)
    private boolean verifyHostKey;

    @StorageParamItem(name = "主机密钥", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_TRANSPORT_SECURITY,
            condition = "verifyHostKey==true", required = false,
            description = "首次连接成功后自动记录，可与服务器上 ssh-keygen -lf /etc/ssh/ssh_host_*_key.pub 输出的指纹核对。服务器密钥确已更换（如重装系统）时，清空此项并保存，下次连接重新记录。",
            order = 11)
    private String hostKey;

}