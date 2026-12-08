package im.zhaojun.zfile.module.onlyoffice.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
@Schema(description = "OnlyOffice 配置连通性测试请求")
public class OnlyOfficeConfigTestRequest {

    @Schema(description = "OnlyOffice DocumentServer 服务地址(完整 URL, 含 http:// 或 https://)", example = "http://office.zfile.vip")
    private String onlyOfficeUrl;

    @Schema(description = "OnlyOffice Secret, 为空则仅校验地址连通、跳过密钥校验", example = "YOUR_ONLY_OFFICE_SECRET")
    private String onlyOfficeSecret;

}