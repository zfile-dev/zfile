package im.zhaojun.zfile.module.dns.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

@Data
@Schema(description = "DNS 解析结果")
public class DnsResolveResult implements Serializable {

    @Schema(title = "是否成功")
    private Boolean success;

    @Schema(title = "解析出的 IP 列表")
    private List<String> ips;

    @Schema(title = "耗时毫秒")
    private Long costMs;

    @Schema(title = "错误信息")
    private String error;

}