package im.zhaojun.zfile.module.storage.model.param;

import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.enums.StorageParamItemAnnoEnum;
import lombok.Getter;

/**
 * 华为云初始化参数
 *
 * @author zhaojun
 */
@Getter
public class HuaweiParam extends S3BaseParam {

    /**
     * 华为 OBS 对 aws-chunked 写入请求会返回内容 SHA-256 不匹配。
     */
    @StorageParamItem(group = StorageParamItem.GROUP_ADVANCED, defaultValue = "false", onlyOverwrite = { StorageParamItemAnnoEnum.DEFAULT_VALUE })
    private boolean chunkedEncodingEnabled;

}