package im.zhaojun.zfile.module.dns.request;

import im.zhaojun.zfile.module.dns.enums.DnsModeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
@Schema(description = "DNS 设置请求")
public class UpdateDnsSettingRequest {

    @NotNull(message = "DNS 模式不能为空")
    @Schema(title = "DNS 模式", requiredMode = Schema.RequiredMode.REQUIRED)
    private DnsModeEnum dnsMode;

    @Schema(title = "自定义 DNS 地址", example = "223.5.5.5:53")
    private String customDnsServer;

}