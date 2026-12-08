package im.zhaojun.zfile.module.storage.model.param;

import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.annotation.StorageParamSelectOption;
import im.zhaojun.zfile.module.storage.enums.StorageParamItemAnnoEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageParamTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.WebdavCopyFallbackLevel;
import lombok.Getter;

/**
 * WebDav 初始化参数
 *
 * @author zhaojun
 */
@Getter
public class WebdavParam extends ProxyTransferParam {

    @StorageParamItem(key = "url", name = "WebDAV地址", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_SERVER_ADDR,
            order = 1)
    private String url;

    @StorageParamItem(key = "username", name = "用户名", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_SERVER_ADDR,
            required = false, order = 2)
    private String username;

    @StorageParamItem(key = "password", name = "密码", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_SERVER_ADDR,
            required = false, order = 3)
    private String password;

    @StorageParamItem(name = "基路径", group = StorageParamItem.GROUP_PATH, required = false, defaultValue = "/", description = "基路径表示该存储源哪个目录在 ZFile 中作为根目录，如： '/'，'/文件夹1'", order = 4)
    private String basePath;

    @StorageParamItem(key = "redirectMode", name = "重定向模式", group = StorageParamItem.GROUP_ADVANCED,
            subGroup = StorageParamItem.SUB_GROUP_DOWNLOAD_SETTINGS,
            condition = "domain?==", type = StorageParamTypeEnum.SWITCH, required = false, defaultValue = "false", description = "启用后下载会直接重定向到 Webdav 原地址，即<font style=\"font-weight: bold\">WebDAV地址/文件路径/文件名</font>，而不是中转下载.（此功能需 WebDAV 服务端支持匿名下载，因为中转下载时会携带认证信息）", order = 5)
    private boolean redirectMode;

    @StorageParamItem(name = "文件复制回退", group = StorageParamItem.GROUP_ADVANCED,
            subGroup = StorageParamItem.SUB_GROUP_COPY_SETTINGS,
            type = StorageParamTypeEnum.SELECT,
            options = {
                @StorageParamSelectOption(value = "none", label = "不回退"),
                @StorageParamSelectOption(value = "serverSide", label = "服务端 COPY+MOVE"),
                @StorageParamSelectOption(value = "stream", label = "流式下载再上传")
            },
            defaultValue = "serverSide", required = false,
            description = "默认仅在 COPY 不兼容时使用服务端 COPY+MOVE，文件内容不经过 ZFile。流式回退会经由 ZFile 下载再上传，不落盘且不整文件占用内存，但会产生双倍文件流量。",
            order = 6)
    private String copyFallbackLevel;

    /**
     * 获取有效的 WebDAV 文件复制回退级别.
     *
     * @return  WebDAV 文件复制回退级别
     */
    public WebdavCopyFallbackLevel getEffectiveCopyFallbackLevel() {
        return WebdavCopyFallbackLevel.fromValue(copyFallbackLevel);
    }

    @StorageParamItem(group = StorageParamItem.GROUP_ADVANCED, hidden = true, onlyOverwrite = { StorageParamItemAnnoEnum.HIDDEN })
    private String domain;

    @StorageParamItem(group = StorageParamItem.GROUP_PROXY, condition = "domain?==&&redirectMode==false", onlyOverwrite = StorageParamItemAnnoEnum.CONDITION)
    private boolean proxyPrivate;

    @StorageParamItem(group = StorageParamItem.GROUP_PROXY, condition = "domain?==&&redirectMode==false", onlyOverwrite = StorageParamItemAnnoEnum.CONDITION)
    private Integer proxyLimitSpeed;

    @StorageParamItem(group = StorageParamItem.GROUP_PROXY, condition = "domain?==&&redirectMode==false", onlyOverwrite = StorageParamItemAnnoEnum.CONDITION)
    private boolean proxyLinkForceDownload;

}