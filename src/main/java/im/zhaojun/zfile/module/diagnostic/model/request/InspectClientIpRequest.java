package im.zhaojun.zfile.module.diagnostic.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "客户端 IP 识别检查请求")
public class InspectClientIpRequest {

    @Schema(description = "完整的客户端真实 IP 请求头识别顺序，多个请求头用换行分隔")
    private String customClientIpHeaders;

    @Schema(description = "可信代理 IP/CIDR，多个规则用换行分隔")
    private String trustedProxyCidrs;

}