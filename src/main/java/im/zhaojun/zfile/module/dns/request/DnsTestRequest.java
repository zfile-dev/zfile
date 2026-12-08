package im.zhaojun.zfile.module.dns.request;

import im.zhaojun.zfile.module.dns.enums.DnsTestModeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
@Schema(description = "DNS 在线测试请求")
public class DnsTestRequest {

    @NotBlank(message = "测试域名不能为空")
    @Schema(title = "测试域名", requiredMode = Schema.RequiredMode.REQUIRED, example = "www.zfile.vip")
    private String domain;

    @Schema(title = "自定义 DNS 地址", example = "223.5.5.5")
    private String customDnsServer;

    @NotNull(message = "测试模式不能为空")
    @Schema(title = "测试模式(system/custom/both)", requiredMode = Schema.RequiredMode.REQUIRED, example = "both")
    private DnsTestModeEnum mode;

}