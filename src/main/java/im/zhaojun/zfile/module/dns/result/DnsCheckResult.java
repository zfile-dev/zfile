package im.zhaojun.zfile.module.dns.result;

import im.zhaojun.zfile.module.dns.enums.DnsModeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;

@Data
@Schema(description = "DNS 检测结果")
public class DnsCheckResult implements Serializable {

    @Schema(title = "测试域名")
    private String domain;

    @Schema(title = "当前 DNS 模式，双路测试(both)时为空")
    private DnsModeEnum dnsMode;

    @Schema(title = "自定义 DNS 地址")
    private String customDnsServer;

    @Schema(title = "系统 DNS 解析结果")
    private DnsResolveResult systemResolve;

    @Schema(title = "自定义 DNS 解析结果")
    private DnsResolveResult customResolve;

    @Schema(title = "检测状态(success/warn/fail/unknown)")
    private String status;

    @Schema(title = "检测摘要")
    private String message;

    @Schema(title = "检测时间戳")
    private Long checkTime;

}