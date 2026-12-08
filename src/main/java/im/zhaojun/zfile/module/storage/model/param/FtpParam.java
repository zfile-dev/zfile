package im.zhaojun.zfile.module.storage.model.param;

import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.annotation.StorageParamSelectOption;
import im.zhaojun.zfile.module.storage.annotation.impl.EncodingStorageParamSelect;
import im.zhaojun.zfile.module.storage.enums.StorageParamItemAnnoEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageParamTypeEnum;
import im.zhaojun.zfile.module.storage.service.impl.FtpServiceImpl;
import lombok.Getter;

/**
 * FTP 存储初始化参数
 *
 * @author zhaojun
 */
@Getter
public class FtpParam extends ProxyTransferParam {

    public static final String PROTOCOL_FTP = "ftp";

    public static final String PROTOCOL_FTPS_EXPLICIT = "ftpsExplicit";

    public static final String PROTOCOL_FTPS_IMPLICIT = "ftpsImplicit";

    @StorageParamItem(name = "域名或 IP", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_SERVER_ADDR,
            order = 1)
    private String host;

    @StorageParamItem(name = "端口", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_SERVER_ADDR,
            order = 2)
    private int port;

    @StorageParamItem(name = "用户名", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_SERVER_ADDR,
            required = false, order = 3, description = "如果是匿名访问，不填写保存失败的话，可能用户名需要写 anonymous")
    private String username;

    @StorageParamItem(name = "密码", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_SERVER_ADDR,
            required = false, order = 4)
    private String password;

    @StorageParamItem(name = "连接协议", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_SERVER_ADDR,
            type = StorageParamTypeEnum.SELECT,
            options = {
                    @StorageParamSelectOption(value = PROTOCOL_FTP, label = "FTP（不加密）"),
                    @StorageParamSelectOption(value = PROTOCOL_FTPS_EXPLICIT, label = "FTPS（显式 TLS）"),
                    @StorageParamSelectOption(value = PROTOCOL_FTPS_IMPLICIT, label = "FTPS（隐式 TLS）")
            },
            defaultValue = PROTOCOL_FTP,
            description = "显式 FTPS 通常使用 21 端口，隐式 FTPS 通常使用 990 端口，请填写服务端实际端口。FTPS 校验证书及域名，并加密控制和数据连接。",
            order = 5)
    private String ftpProtocol = PROTOCOL_FTP;

    @StorageParamItem(name = "编码格式",
            group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_SERVER_ADDR,
            defaultValue = "UTF-8",
            type = StorageParamTypeEnum.SELECT,
            optionsClass = EncodingStorageParamSelect.class,
            description = "表示文件夹及文件名称的编码格式，不表示文本内容的编码格式.", order = 6)
    private String encoding;

    @StorageParamItem(name = "基路径", group = StorageParamItem.GROUP_PATH, defaultValue = "/", description = "基路径表示该存储源哪个目录在 ZFile 中作为根目录，如： '/'，'/文件夹1'", order = 7)
    private String basePath;

    @StorageParamItem(group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_DOWNLOAD_SETTINGS,
            onlyOverwrite = { StorageParamItemAnnoEnum.GROUP, StorageParamItemAnnoEnum.SUB_GROUP })
    private String domain;

    @StorageParamItem(name = "FTP 模式",
                subGroup = StorageParamItem.SUB_GROUP_SERVER_ADDR,
                group = StorageParamItem.GROUP_CONNECTION,
                type = StorageParamTypeEnum.SELECT,
                options = {
                    @StorageParamSelectOption(value = FtpServiceImpl.FTP_MODE_ACTIVE, label = "主动模式"),
                    @StorageParamSelectOption(value = FtpServiceImpl.FTP_MODE_PASSIVE, label = "被动模式")
                },
                defaultValue = "passive",
                description = "主动模式为 FTP 服务端主动连接客户端(随机开放端口，需保证防火墙无限制端口)，被动模式为 FTP 服务端被动等待客户端连接.",
            order = 8)
    private String ftpMode;

    @StorageParamItem(name = "支持 Range", group = StorageParamItem.GROUP_ADVANCED,
            subGroup = StorageParamItem.SUB_GROUP_DOWNLOAD_SETTINGS,
            condition = "domain==", type = StorageParamTypeEnum.SWITCH, defaultValue = "false", description = "启用后会支持多线程下载、断点续传、下载显示进度，但会对 FTP 服务端带来更大压力", order = 9)
    private boolean enableRange;

    public static boolean isValidProtocol(String protocol) {
        return PROTOCOL_FTP.equals(protocol)
                || PROTOCOL_FTPS_EXPLICIT.equals(protocol)
                || PROTOCOL_FTPS_IMPLICIT.equals(protocol);
    }

}