package im.zhaojun.zfile.module.storage.model.param;

import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.enums.StorageParamItemAnnoEnum;
import lombok.Getter;

/**
 * 腾讯云初始化参数
 *
 * @author zhaojun
 */
@Getter
public class TencentParam extends S3BaseParam {

    @StorageParamItem(key = "secretId", name = "SecretId", group = StorageParamItem.GROUP_CONNECTION, order = 1)
    private String accessKey;

    @StorageParamItem(name = "SecretKey", group = StorageParamItem.GROUP_CONNECTION, order = 2)
    private String secretKey;

    @StorageParamItem(group = StorageParamItem.GROUP_PATH, description = "如果使用自定义加速域名，请在腾讯云控制台关闭回源鉴权功能，否则同时勾选下面的私有空间时会冲突导致下载失败.", onlyOverwrite = { StorageParamItemAnnoEnum.DESCRIPTION })
    private String domain;

    @StorageParamItem(name = "单连接限速", group = StorageParamItem.GROUP_ADVANCED,
            subGroup = StorageParamItem.SUB_GROUP_TRANSFER_LIMIT,
            order = 55, required = false, description = "可限制单连接的下载速度, 单位为 KB/s, 最小为 100. (多线程下载, 则为每个线程最大速度)")
    private Integer limitSpeed;

    @StorageParamItem(group = StorageParamItem.GROUP_ADVANCED, description = "私有空间会生成带签名的下载链接. <font color=\"red\">如您使用自定义CDN域名，且在腾讯云开启了回源鉴权，请务必关闭此选项。</font>", onlyOverwrite = { StorageParamItemAnnoEnum.DESCRIPTION })
    private boolean isPrivate;

    /**
     * 腾讯云 COS 不支持 aws-chunked 编码，写入请求会被拒绝。
     */
    @StorageParamItem(group = StorageParamItem.GROUP_ADVANCED, defaultValue = "false", onlyOverwrite = { StorageParamItemAnnoEnum.DEFAULT_VALUE })
    private boolean chunkedEncodingEnabled;

    public Integer getLimitSpeed() {
        return clampLimitSpeed(limitSpeed);
    }

}