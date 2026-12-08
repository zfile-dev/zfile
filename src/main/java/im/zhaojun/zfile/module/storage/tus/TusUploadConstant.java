package im.zhaojun.zfile.module.storage.tus;

import java.time.Duration;

/**
 * tus 相关常量
 *
 * @author zhaojun
 */
public class TusUploadConstant {

    private TusUploadConstant() {
    }

    /**
     * 默认 tus 上传 URI, 请不要修改此值
     */
    public static final String DEFAULT_UPLOAD_URI = "/api/tus/upload";

    /**
     * 默认上传过期时间: 24 小时，单位毫秒。会话在最后一次写入数据 24 小时后过期，过期会话由清理任务删除，
     * 包括转存后未能删除的已完成会话。
     */
    public static final long DEFAULT_UPLOAD_EXPIRATION = 24 * 60 * 60 * 1000L;

    /**
     * 默认单文件最大上传大小: 10GB
     */
    public static final long DEFAULT_MAX_UPLOAD_SIZE = 10L * 1024 * 1024 * 1024;

    /**
     * 控制器在 tus 处理请求之外读取、转存或删除会话时等待上传锁的最长时间，与 tus 处理 HEAD、DELETE 请求时的等待上限一致。
     * 持有锁的通常是只读取会话信息的 HEAD 请求，很快释放；仍在接收数据的 PATCH 请求不会被打断，等待超时后返回 423。
     */
    public static final Duration UPLOAD_LOCK_WAIT_TIMEOUT = Duration.ofSeconds(5);

    /**
     * 清理任务执行间隔: 10 分钟
     */
    public static final long CLEANUP_INTERVAL_MS = 10 * 60 * 1000L;

    /**
     * 清理任务首次执行延迟: 1 分钟
     */
    public static final long CLEANUP_INITIAL_DELAY_MS = 60 * 1000L;

    /**
     * 上传请求的 Metadata，分别表示存储源 Key、路径、文件名
     */
    public static final String META_STORAGE_KEY = "storageKey";

    public static final String META_PATH = "path";

    public static final String META_FILENAME = "filename";

    /**
     * 上传请求的 Metadata: 上传冲突处理策略
     */
    public static final String META_CONFLICT_STRATEGY = "conflictStrategy";

    /**
     * 上传请求的 Metadata: 写入存储源的方式。值为 {@link #COMPLETION_BY_REQUEST} 时，最后一个 PATCH 只保存数据，
     * 由客户端随后调用完成接口写入存储源；未声明的会话在最后一个 PATCH 请求中直接写入。
     */
    public static final String META_COMPLETION = "completion";

    public static final String COMPLETION_BY_REQUEST = "request";

}