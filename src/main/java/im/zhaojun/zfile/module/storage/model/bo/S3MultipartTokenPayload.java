package im.zhaojun.zfile.module.storage.model.bo;

import lombok.Data;
import org.springframework.aot.hint.annotation.RegisterReflectionForBinding;

/**
 * S3 分片上传 Token 载荷。
 */
@Data
@RegisterReflectionForBinding
public class S3MultipartTokenPayload {

    /**
     * 存储源 ID。
     */
    private Integer storageId;

    /**
     * 桶名称。
     */
    private String bucket;

    /**
     * 对象完整 Key。
     */
    private String key;

    /**
     * S3 Multipart Upload ID。
     */
    private String uploadId;

    /**
     * 单片大小。
     */
    private Long partSize;

    /**
     * 完成分片时是否要求目标对象仍不存在.
     */
    private Boolean failIfExists;

    /**
     * 过期时间戳，毫秒。
     */
    private Long expireAt;

}