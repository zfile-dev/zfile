package im.zhaojun.zfile.module.storage.model.param;

import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.enums.StorageParamItemAnnoEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageParamTypeEnum;
import lombok.Getter;

/**
 * 本地存储初始化参数
 *
 * @author zhaojun
 */
@Getter
public class LocalParam extends ProxyTransferParam {

    @StorageParamItem(group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_DOWNLOAD_SETTINGS,
            onlyOverwrite = { StorageParamItemAnnoEnum.GROUP, StorageParamItemAnnoEnum.SUB_GROUP })
    private String domain;

    @StorageParamItem(name = "文件路径", group = StorageParamItem.GROUP_PATH, order = 1, description = "只支持绝对路径")
    private String filePath;

    @StorageParamItem(name = "允许多线程下载", group = StorageParamItem.GROUP_PROXY,
            subGroup = StorageParamItem.SUB_GROUP_DOWNLOAD_SETTINGS,
            order = 11, condition = "domain==", type = StorageParamTypeEnum.SWITCH, defaultValue = "true", description = "如禁止多线程下载, 同样也会禁止断点续传(因为这两者原理一样)")
    private boolean enableRange;

}