package im.zhaojun.zfile.module.config.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 站点访问控制请求参数类
 *
 * @author zhaojun
 */
@Data
@Schema(description = "站点访问控制参数类")
public class UpdateAccessSettingRequest {

    @Schema(title = "访问 ip 黑名单", example = "162.13.1.0/24\n192.168.1.1")
    private String accessIpBlocklist;

    @Schema(title = "访问 ua 黑名单", example = "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36*")
    private String accessUaBlocklist;

    @Schema(title = "自定义客户端真实 IP 请求头",
            description = "完整的客户端真实 IP 请求头识别顺序，多个请求头用换行分隔。系统不会静默追加其他请求头。",
            example = "CF-Connecting-IP\nEO-Connecting-IP\nTrue-Client-IP\nX-Forwarded-For\nX-Real-IP")
    private String customClientIpHeaders;

    @Schema(title = "可信代理 IP/CIDR",
            description = "只有 TCP 对端地址命中这些规则时，才读取客户端真实 IP 请求头。多个规则用换行分隔。",
            example = "127.0.0.1/32\n10.0.0.0/8")
    private String trustedProxyCidrs;

}