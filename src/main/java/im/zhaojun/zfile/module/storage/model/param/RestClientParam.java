package im.zhaojun.zfile.module.storage.model.param;

import im.zhaojun.zfile.core.net.rest.config.RestClientProfile;
import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import im.zhaojun.zfile.module.storage.model.enums.StorageParamTypeEnum;
import lombok.Getter;

import java.time.Duration;

/**
 * 存储源 HTTP 客户端参数。
 *
 * @author zhaojun
 */
@Getter
public class RestClientParam extends OptionalProxyTransferParam {

    // ========== 超时配置 ==========
    @StorageParamItem(name = "连接超时(秒)", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_NETWORK_TIMEOUT,
            required = false, defaultValue = "5",
            type = StorageParamTypeEnum.NUMBER,
            description = "建立连接的超时时间", order = 220)
    private Integer connectTimeoutSecond;

    @StorageParamItem(name = "读取超时(秒)", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_NETWORK_TIMEOUT,
            required = false, defaultValue = "10",
            type = StorageParamTypeEnum.NUMBER,
            description = "读取响应的超时时间", order = 221)
    private Integer readTimeoutSecond;

    // ========== 网络代理配置 ==========
    // 放在连接信息分组并前置(order=0): 编辑期换取令牌、拉取 drives / sites 等辅助探测需先经此代理出站,
    // 故代理下拉需排在凭据等字段之前。
    @StorageParamItem(name = "网络代理", group = StorageParamItem.GROUP_CONNECTION,
            subGroup = StorageParamItem.SUB_GROUP_NETWORK_PROXY,
            required = false,
            type = StorageParamTypeEnum.SELECT,
            description = "从代理池选择访问该存储源第三方 API 时使用的网络出口代理, 留空则不使用代理; "
                    + "与「代理上传/下载」(服务器中转流量)无关", order = 0)
    private Integer proxyId;

    /**
     * 将超时参数应用到 RestClient 配置。
     *
     * @param   builder
     *          RestClient 配置构建器
     */
    public void applyTo(RestClientProfile.RestClientProfileBuilder builder) {
        if (connectTimeoutSecond != null) {
            builder.connectTimeout(Duration.ofSeconds(connectTimeoutSecond));
        }
        if (readTimeoutSecond != null) {
            builder.readTimeout(Duration.ofSeconds(readTimeoutSecond));
        }
    }

}