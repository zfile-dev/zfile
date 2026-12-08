package im.zhaojun.zfile.module.storage.model.param;

import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.enums.StorageParamItemAnnoEnum;
import lombok.Getter;

/**
 * 七牛云初始化参数
 *
 * @author zhaojun
 */
@Getter
public class QiniuParam extends S3BaseParam {

    /**
     * 七牛 KODO 不支持 aws-chunked 写入请求，会返回 NotImplemented。
     */
    @StorageParamItem(group = StorageParamItem.GROUP_ADVANCED, defaultValue = "false", onlyOverwrite = { StorageParamItemAnnoEnum.DEFAULT_VALUE })
    private boolean chunkedEncodingEnabled;

}