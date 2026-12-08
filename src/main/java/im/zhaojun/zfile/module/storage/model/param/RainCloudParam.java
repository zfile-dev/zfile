package im.zhaojun.zfile.module.storage.model.param;

import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.enums.StorageParamItemAnnoEnum;
import lombok.Getter;

/**
 * 雨云初始化参数，连接默认值参与参数加载但不在表单展示。
 */
@Getter
public class RainCloudParam extends S3Param {

    @StorageParamItem(name = "API 端点", group = StorageParamItem.GROUP_CONNECTION, order = 30,
            description = "雨云对象存储接入点，如 cn-nb2.rains3.com")
    private String endPoint;

    @StorageParamItem(group = StorageParamItem.GROUP_CONNECTION, hidden = true, defaultValue = "https",
            onlyOverwrite = { StorageParamItemAnnoEnum.HIDDEN, StorageParamItemAnnoEnum.DEFAULT_VALUE })
    private String endPointScheme;

    @StorageParamItem(group = StorageParamItem.GROUP_CONNECTION, hidden = true, defaultValue = "us-east-2",
            onlyOverwrite = { StorageParamItemAnnoEnum.HIDDEN, StorageParamItemAnnoEnum.DEFAULT_VALUE })
    private String region;

    @StorageParamItem(group = StorageParamItem.GROUP_CONNECTION, hidden = true, defaultValue = "path-style",
            onlyOverwrite = { StorageParamItemAnnoEnum.HIDDEN, StorageParamItemAnnoEnum.DEFAULT_VALUE })
    private String pathStyle;

}