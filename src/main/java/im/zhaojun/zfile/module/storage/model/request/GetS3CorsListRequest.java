package im.zhaojun.zfile.module.storage.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 获取 S3 bucket 跨域 (CORS) 配置请求类
 *
 * @author zhaojun
 */
@Data
@Schema(title="S3 bucket 跨域配置请求类")
public class GetS3CorsListRequest {

    @NotBlank(message = "accessKey 不能为空")
    @Schema(title = "accessKey", requiredMode = Schema.RequiredMode.REQUIRED, example = "YOUR_ACCESS_KEY")
    private String accessKey;

    @NotBlank(message = "secretKey 不能为空")
    @Schema(title = "secretKey", requiredMode = Schema.RequiredMode.REQUIRED, example = "YOUR_SECRET_KEY")
    private String secretKey;

    @NotBlank(message = "EndPoint 不能为空")
    @Schema(title = "Endpoint 接入点", requiredMode = Schema.RequiredMode.REQUIRED, example = "oss-cn-beijing.aliyuncs.com")
    private String endPoint;

    @Schema(title = "EndPoint 协议", description = "EndPoint 未包含协议时使用", defaultValue = "http", example = "https")
    private String endPointScheme = "http";

    @Schema(title = "域名风格", description = "path-style 为路径风格，bucket-virtual-hosting 为虚拟主机风格", example = "path-style")
    private String pathStyle;

    @Schema(title = "region", description = "留空时从 EndPoint 推断，推断不出时使用 us-east-1", example = "cn-beijing")
    private String region;

    @Schema(title = "存储桶名称", requiredMode = Schema.RequiredMode.REQUIRED, example = "zfile-bucket")
    private String bucketName;

    @Schema(title = "网络出站代理 ID", description = "从代理池选择的网络出站代理 ID, 留空则不使用代理", example = "1")
    private Integer proxyId;

}