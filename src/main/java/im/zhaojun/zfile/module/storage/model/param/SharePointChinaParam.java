package im.zhaojun.zfile.module.storage.model.param;

import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.enums.StorageParamItemAnnoEnum;
import lombok.Getter;

/**
 * SharePoint 世纪互联初始化参数
 *
 * @author zhaojun
 */
@Getter
public class SharePointChinaParam extends SharePointParam {

    @StorageParamItem(group = StorageParamItem.GROUP_CONNECTION, defaultValue = "${zfile.onedrive-china.clientId}",
            onlyOverwrite = { StorageParamItemAnnoEnum.DEFAULT_VALUE })
    private String clientId;

    @StorageParamItem(group = StorageParamItem.GROUP_CONNECTION, defaultValue = "${zfile.onedrive-china.clientSecret}",
            onlyOverwrite = { StorageParamItemAnnoEnum.DEFAULT_VALUE })
    private String clientSecret;

    @StorageParamItem(group = StorageParamItem.GROUP_CONNECTION, defaultValue = "${zfile.onedrive-china.redirectUri}",
            onlyOverwrite = { StorageParamItemAnnoEnum.DEFAULT_VALUE })
    private String redirectUri;

}