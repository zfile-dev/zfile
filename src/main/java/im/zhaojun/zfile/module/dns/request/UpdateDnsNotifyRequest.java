package im.zhaojun.zfile.module.dns.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
@Schema(description = "DNS 登录提醒开关请求")
public class UpdateDnsNotifyRequest {

    @NotNull(message = "提醒开关不能为空")
    @Schema(title = "是否关闭 DNS 登录提醒", description = "true 关闭登录后 DNS 异常弹窗", requiredMode = Schema.RequiredMode.REQUIRED)
    private Boolean disabled;

}