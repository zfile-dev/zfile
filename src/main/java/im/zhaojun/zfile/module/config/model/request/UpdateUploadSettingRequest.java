package im.zhaojun.zfile.module.config.model.request;

import im.zhaojun.zfile.module.storage.constant.S3MultipartConstants;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "上传配置请求参数")
public class UpdateUploadSettingRequest {

    @Schema(title = "tus 上传缓存存储路径", example = "/tmp/tus")
    private String tusStoragePath;

    @Schema(title = "tus 上传会话过期时间（毫秒）", example = "86400000")
    @Min(value = 1, message = "tus 会话过期时间必须大于 0")
    private Long tusUploadExpiration;

    @Schema(title = "tus 上传分片大小（字节）", example = "5242880")
    @Min(value = 1, message = "上传分片大小必须大于 0")
    private Integer tusChunkSize;

    @Schema(title = "tus 单文件最大上传大小（字节）", example = "10737418240")
    @Min(value = 1, message = "单文件最大上传大小必须大于 0")
    private Long tusMaxUploadSize;

    @Schema(title = "最大同时上传文件数", example = "5")
    @Min(value = 1, message = "最大同时上传文件数必须大于 0")
    private Integer maxFileUploads;

    @Schema(title = "OneDrive 上传分片大小（字节）", example = "10485760")
    @Min(value = 1, message = "OneDrive 分片大小必须大于 0")
    private Integer onedriveChunkSize;

    @Schema(title = "S3 上传分片大小（字节）", example = "5242880")
    @Min(value = S3MultipartConstants.MIN_PART_SIZE, message = "S3 分片大小至少为 5 MB")
    private Integer s3ChunkSize;

    @Schema(title = "又拍云上传分片大小（字节）", example = "5242880")
    @Min(value = 1, message = "又拍云分片大小必须大于 0")
    private Integer upyunChunkSize;

    @Schema(title = "上传忽略文件规则", description = "多个规则用换行分隔，支持 * 通配符", example = ".DS_Store\nThumbs.db\ndesktop.ini\n._*")
    private String uploadIgnorePatterns;

}