package im.zhaojun.zfile.module.dns.result;

import im.zhaojun.zfile.module.dns.enums.DnsModeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;

@Data
@Schema(description = "DNS 状态结果")
public class DnsStatusResult implements Serializable {

    @Schema(title = "当前 DNS 模式")
    private DnsModeEnum dnsMode;

    @Schema(title = "自定义 DNS 地址")
    private String customDnsServer;

    @Schema(title = "最近检测时间戳")
    private Long lastCheckTime;

    @Schema(title = "最近检测状态")
    private String lastCheckStatus;

    @Schema(title = "最近检测摘要")
    private String lastCheckMessage;

    @Schema(title = "最近检测详情")
    private DnsCheckResult lastCheckDetails;

    @Schema(title = "是否关闭 DNS 登录提醒")
    private Boolean loginNotifyDisabled;

}