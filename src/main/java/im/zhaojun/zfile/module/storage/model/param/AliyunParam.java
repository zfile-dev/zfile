package im.zhaojun.zfile.module.storage.model.param;

import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.enums.StorageParamItemAnnoEnum;
import lombok.Getter;

/**
 * 阿里云初始化参数
 *
 * @author zhaojun
 */
@Getter
public class AliyunParam extends S3BaseParam {

    @StorageParamItem(name = "单连接限速", group = StorageParamItem.GROUP_ADVANCED,
            subGroup = StorageParamItem.SUB_GROUP_TRANSFER_LIMIT,
            order = 65, required = false, description = "可限制单连接的下载速度, 单位为 KB/s, 最小为 100. (多线程下载, 则为每个线程最大速度)")
    private Integer limitSpeed;

    /**
     * 阿里云 OSS 不支持 aws-chunked 编码，写入请求会被拒绝。
     */
    @StorageParamItem(group = StorageParamItem.GROUP_ADVANCED, defaultValue = "false", onlyOverwrite = { StorageParamItemAnnoEnum.DEFAULT_VALUE })
    private boolean chunkedEncodingEnabled;

    public Integer getLimitSpeed() {
        return clampLimitSpeed(limitSpeed);
    }

}