package im.zhaojun.zfile.module.storage.constant;

/**
 * S3 分片上传相关默认常量。
 */
public final class S3MultipartConstants {

    /**
     * 默认分片大小，10MB。
     */
    public static final long DEFAULT_PART_SIZE = 10 * 1024 * 1024L;

    /**
     * S3 允许的最小分片大小（除最后一片），5MB。
     */
    public static final long MIN_PART_SIZE = 5 * 1024 * 1024L;

    /**
     * 预签名 Token 默认有效期（秒）。
     */
    public static final int DEFAULT_TOKEN_EXPIRE_SECONDS = 3600;

    private S3MultipartConstants() {
    }

}