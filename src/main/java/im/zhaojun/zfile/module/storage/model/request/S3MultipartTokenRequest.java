package im.zhaojun.zfile.module.storage.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 只携带上传会话 token 的 S3 分片上传请求，用于查询已上传分片和终止上传。
 */
@Data
public class S3MultipartTokenRequest {

    @Schema(description = "上传会话 token")
    @NotBlank(message = "token 不能为空")
    private String token;

}