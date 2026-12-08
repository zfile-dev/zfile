package im.zhaojun.zfile.module.storage.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class S3MultipartSignPartRequest {

    @Schema(description = "上传会话 token")
    @NotBlank(message = "token 不能为空")
    private String token;

    @Schema(description = "分片序号，从 1 开始")
    @NotNull(message = "partNumber 不能为空")
    @Min(value = 1, message = "partNumber 需大于等于 1")
    private Integer partNumber;

    @Schema(description = "分片长度，可选，用于校验")
    private Long contentLength;

}