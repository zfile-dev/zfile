package im.zhaojun.zfile.module.storage.model.param;

import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import lombok.Getter;

/**
 * SharePoint 初始化参数
 *
 * @author zhaojun
 */
@Getter
public class SharePointParam extends MicrosoftDriveParam {

    @StorageParamItem(name = "clientId", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_OAUTH_APP,
            defaultValue = "${zfile.onedrive.clientId}", order = 1)
    private String clientId;

    @StorageParamItem(name = "SecretKey", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_OAUTH_APP,
            defaultValue = "${zfile.onedrive.clientSecret}", order = 2)
    private String clientSecret;

    @StorageParamItem(name = "网站", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_SITE,
            order = 5, description = "如此处选择不到网站，请检查世纪互联中网站隐私设置是否为\"公用-组织中的任何人都可访问此站点\"")
    private String siteId;

    @StorageParamItem(name = "文档库", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_SITE,
            order = 6, description = "存储源根目录所在的文档库，可在网站的「网站内容」中新建。")
    private String listId;

}