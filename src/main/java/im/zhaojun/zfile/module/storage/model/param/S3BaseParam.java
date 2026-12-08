package im.zhaojun.zfile.module.storage.model.param;

import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.annotation.StorageParamSelectOption;
import im.zhaojun.zfile.module.storage.model.enums.StorageParamTypeEnum;
import lombok.Getter;

/**
 * S3 通用参数
 *
 * @author zhaojun
 */
@Getter
public class S3BaseParam extends OptionalProxyTransferParam {

    @StorageParamItem(name = "AccessKey", group = StorageParamItem.GROUP_CONNECTION, order = 10)
    private String accessKey;

    @StorageParamItem(name = "SecretKey", group = StorageParamItem.GROUP_CONNECTION, order = 20)
    private String secretKey;

    @StorageParamItem(name = "区域", group = StorageParamItem.GROUP_CONNECTION, order = 30, description = "如下拉列表中没有的区域，或想使用内网地址，可直接输入后回车，如: xxx-cn-beijing.example.com")
    private String endPoint;

    @StorageParamItem(name = "EndPoint 协议", group = StorageParamItem.GROUP_CONNECTION, order = 31, description = "指定 EndPoint 使用的协议, 默认为 http",
            type = StorageParamTypeEnum.SELECT,
            options = {
                @StorageParamSelectOption(label = "http", value = "http"),
                @StorageParamSelectOption(label = "https", value = "https")
            },
            defaultValue = "http")
    private String endPointScheme;

    @StorageParamItem(name = "存储空间名称", group = StorageParamItem.GROUP_CONNECTION, order = 40)
    private String bucketName;

    @StorageParamItem(name = "基路径", group = StorageParamItem.GROUP_PATH, order = 50, required = false, defaultValue = "/", description = "基路径表示该存储源哪个目录在 ZFile 中作为根目录，如： '/'，'/文件夹1'")
    private String basePath;

    @StorageParamItem(name = "Bucket 域名 / CDN 加速域名", group = StorageParamItem.GROUP_CONNECTION, required = false, order = 60)
    private String domain;

    @StorageParamItem(name = "是否是私有空间", group = StorageParamItem.GROUP_ADVANCED, subGroup = StorageParamItem.SUB_GROUP_S3_SIGNATURE, order = 70, type = StorageParamTypeEnum.SWITCH, defaultValue = "true", description = "私有空间会生成带签名的下载链接")
    private boolean isPrivate;

    @StorageParamItem(name = "下载签名有效期", group = StorageParamItem.GROUP_ADVANCED, subGroup = StorageParamItem.SUB_GROUP_S3_SIGNATURE, order = 80, condition = "isPrivate==true", required = false, defaultValue = "1800", description = "当为私有空间时, 用于下载签名的有效期, 单位为秒, 如不配置则默认为 1800 秒.")
    private Integer tokenTime;

    @StorageParamItem(name = "启用 aws-chunked 分块编码", group = StorageParamItem.GROUP_ADVANCED,
            subGroup = StorageParamItem.SUB_GROUP_UPLOAD_SETTINGS,
            order = 190, type = StorageParamTypeEnum.SWITCH, required = false, defaultValue = "true",
            description = "服务器向存储源写入文件 (代理上传、新建文件夹等) 时使用 aws-chunked 分块编码. 部分 S3 兼容存储不支持该编码, "
                    + "会报错 aws-chunked encoding is not supported, 此时关闭即可.")
    private boolean chunkedEncodingEnabled;

    @StorageParamItem(name = "跨域配置", group = StorageParamItem.GROUP_ADVANCED,
            subGroup = StorageParamItem.SUB_GROUP_CORS,
            order = 200, defaultValue = "[]")
    private String corsConfigList;

    // ========== 网络代理配置 ==========
    // 放在连接信息分组并前置(order=0): 编辑期获取 Bucket / 跨域配置等辅助探测需先经此代理出站,
    // 故代理下拉需排在凭据 / Bucket 等字段之前。
    @StorageParamItem(name = "网络代理", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_NETWORK_PROXY,
            required = false,
            type = StorageParamTypeEnum.SELECT,
            description = "从代理池选择访问该存储源第三方 API 时使用的网络出口代理, 留空则不使用代理; "
                    + "与「代理上传/下载」(服务器中转流量)无关; 当前 S3 系仅支持 HTTP 代理", order = 0)
    private Integer proxyId;

    /**
     * 单连接限速的生效值，单位 KB/s：未配置为 0 (不限速)，小于 100 按 100，大于 102400 按 102400。
     *
     * @param   limitSpeed
     *          存储源配置的单连接限速
     * @return  生效的单连接限速
     */
    static Integer clampLimitSpeed(Integer limitSpeed) {
        if (limitSpeed == null) {
            return 0;
        }
        return Math.clamp(limitSpeed, 100, 102400);
    }

}