package im.zhaojun.zfile.module.storage.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * S3 分片信息返回体，供前端断点续传使用。
 */
@Data
public class S3MultipartPartResult {

    @Schema(description = "分片序号")
    private Integer partNumber;

    @Schema(description = "分片 ETag")
    private String etag;

    public S3MultipartPartResult(Integer partNumber, String etag) {
        this.partNumber = partNumber;
        this.etag = etag;
    }

}