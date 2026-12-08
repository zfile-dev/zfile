package im.zhaojun.zfile.module.config.model.result;

import im.zhaojun.zfile.core.util.ClientIpUtils;
import im.zhaojun.zfile.module.config.model.request.UpdateAccessSettingRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;

/**
 * @author zhaojun
 */
@Getter
@Schema(description = "访问控制设置响应参数类")
public class AccessConfigResult extends UpdateAccessSettingRequest {

    @Schema(title = "推荐的客户端 IP 请求头", example = "X-Forwarded-For\nX-Real-IP")
    private final String recommendedClientIpHeaders = ClientIpUtils.RECOMMENDED_HEADERS;

    @Schema(title = "推荐的可信代理 IP/CIDR", example = "127.0.0.0/8\n10.0.0.0/8")
    private final String recommendedTrustedProxyCidrs = ClientIpUtils.RECOMMENDED_TRUSTED_PROXY_CIDRS;

    @Schema(title = "Cloudflare 回源 IP/CIDR", example = "173.245.48.0/20\n2400:cb00::/32")
    private final String cloudflareTrustedProxyCidrs = ClientIpUtils.CLOUDFLARE_TRUSTED_PROXY_CIDRS;

}