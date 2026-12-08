package im.zhaojun.zfile.module.storage.model.request.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "更新网络代理测试配置请求")
public class UpdateNetworkProxyTestConfigRequest {

    @Schema(title = "测试目标地址", description = "留空时恢复默认地址", example = "https://www.google.com/generate_204")
    private String targetUrl;

    @Schema(title = "连接超时秒数", description = "范围 1-15 秒，留空时使用默认值", example = "5")
    private Integer connectTimeoutSecond;

    @Schema(title = "响应超时秒数", description = "范围 1-15 秒，留空时使用默认值", example = "10")
    private Integer readTimeoutSecond;

}