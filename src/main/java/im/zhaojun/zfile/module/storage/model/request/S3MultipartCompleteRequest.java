package im.zhaojun.zfile.module.storage.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

@Data
public class S3MultipartCompleteRequest {

    @Schema(description = "上传会话 token")
    @NotBlank(message = "token 不能为空")
    private String token;

    @Schema(description = "已上传分片列表")
    @NotEmpty(message = "parts 不能为空")
    @Valid
    private List<CompletedPartDto> parts;

    @Data
    public static class CompletedPartDto {

        @Schema(description = "分片序号")
        @NotNull(message = "partNumber 不能为空")
        private Integer partNumber;

        @Schema(description = "分片 ETag")
        @NotBlank(message = "etag 不能为空")
        private String etag;

    }

}