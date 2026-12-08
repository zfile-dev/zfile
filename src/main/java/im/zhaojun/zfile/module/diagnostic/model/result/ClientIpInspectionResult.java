package im.zhaojun.zfile.module.diagnostic.model.result;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 客户端 IP 识别检查结果.
 *
 * @param   remoteAddress
 *          TCP 对端地址
 * @param   trustedProxy
 *          TCP 对端是否命中可信代理规则
 * @param   forwardedAddress
 *          按请求头顺序识别出的客户端地址
 * @param   matchedHeader
 *          命中的请求头名称
 * @param   clientIp
 *          当前配置最终生效的客户端 IP
 * @param   headers
 *          各配置请求头的识别详情
 */
@Schema(description = "客户端 IP 识别检查结果")
public record ClientIpInspectionResult(
        String remoteAddress,
        boolean trustedProxy,
        String forwardedAddress,
        String matchedHeader,
        String clientIp,
        List<ClientIpHeaderInspectionResult> headers
) {

    /**
     * 单个客户端 IP 请求头识别结果.
     *
     * @param   headerName
     *          请求头名称
     * @param   present
     *          当前请求是否包含该请求头
     * @param   clientIp
     *          从该请求头中按可信代理链解析出的客户端 IP
     * @param   selected
     *          是否为按配置顺序命中的请求头
     */
    public record ClientIpHeaderInspectionResult(
            String headerName,
            boolean present,
            String clientIp,
            boolean selected
    ) {
    }

}