package im.zhaojun.zfile.module.storage.model.request.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 网络出站代理监控检查请求.
 *
 * @author zhaojun
 */
@Data
@Schema(description = "网络出站代理监控检查请求")
public class NetworkProxyCheckRequest {

    @Schema(title = "代理 ID", example = "1")
    private Integer proxyId;

    @Schema(title = "代理协议", example = "HTTP", description = "HTTP / SOCKS")
    private String type;

    @Schema(title = "代理主机", example = "127.0.0.1")
    private String host;

    @Schema(title = "代理端口", example = "7890")
    private Integer port;

    @Schema(title = "代理认证用户名")
    private String username;

    @Schema(title = "代理认证密码")
    private String password;

    @Schema(title = "目标探测地址(完整 URL), 留空使用全局默认地址")
    private String targetUrl;

    @Schema(title = "连接超时秒数", description = "范围 1-15 秒，留空使用全局测试配置")
    private Integer connectTimeoutSecond;

    @Schema(title = "响应超时秒数", description = "范围 1-15 秒，留空使用全局测试配置")
    private Integer readTimeoutSecond;

}