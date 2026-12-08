package im.zhaojun.zfile.module.diagnostic.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "系统诊断请求")
public class SystemDiagnosticRequest {

    @Schema(description = "管理员浏览器当前访问来源，用于识别局域网地址和 HTTP/HTTPS 混用风险")
    private String browserOrigin;

}