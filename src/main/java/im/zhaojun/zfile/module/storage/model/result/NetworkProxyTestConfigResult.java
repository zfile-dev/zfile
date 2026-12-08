package im.zhaojun.zfile.module.storage.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "网络代理连通性测试配置")
public class NetworkProxyTestConfigResult {

    @Schema(title = "测试目标地址", example = "https://www.google.com/generate_204")
    private String targetUrl;

    @Schema(title = "连接超时秒数", example = "5")
    private Integer connectTimeoutSecond;

    @Schema(title = "响应超时秒数", example = "10")
    private Integer readTimeoutSecond;

}