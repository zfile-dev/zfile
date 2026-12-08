package im.zhaojun.zfile.module.storage.tus;

import cn.hutool.core.io.unit.DataSizeUtil;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.DateUtils;
import im.zhaojun.zfile.module.storage.model.result.TusStorageStatusResult;
import lombok.extern.slf4j.Slf4j;
import me.desair.tus.server.TusFileUploadService;
import org.springframework.stereotype.Component;

import java.nio.file.Paths;
import java.util.Objects;

/**
 * tus 服务管理器，用于根据系统配置创建/刷新 {@link TusFileUploadService} 实例。
 *
 * @author zhaojun
 */
@Slf4j
@Component
public class TusUploadServiceManager {

    private volatile TusFileUploadService tusFileUploadService;

    /**
     * 当前配置的存储路径，用于判断是否需要刷新
     */
    private volatile String currentStoragePath;

    /**
     * 当前配置的过期时间，用于判断是否需要刷新
     */
    private volatile Long currentUploadExpiration;

    /**
     * 当前配置的最大上传大小，用于判断是否需要刷新
     */
    private volatile Long currentMaxUploadSize;

    /**
     * 获取当前 tus 服务实例，若不存在则返回 null，需要调用方先调用 refresh 初始化。
     *
     * @return  tus 服务实例，可能为 null
     */
    public TusFileUploadService currentService() {
        return tusFileUploadService;
    }

    /**
     * 解析 tus 缓存存储路径。
     *
     * @param   storagePath
     *          原始配置路径
     * @return  归一化后的缓存存储路径
     */
    public static String resolveStoragePath(String storagePath) {
        return StringUtils.isBlank(storagePath)
                ? Paths.get(System.getProperty("java.io.tmpdir"), "tus").toString()
                : storagePath;
    }

    /**
     * 解析 tus 上传会话过期时间。
     *
     * @param   uploadExpiration
     *          原始配置值
     * @return  归一化后的过期时间
     */
    public static Long resolveUploadExpiration(Long uploadExpiration) {
        if (uploadExpiration == null || uploadExpiration <= 0) {
            return TusUploadConstant.DEFAULT_UPLOAD_EXPIRATION;
        }
        return uploadExpiration;
    }

    /**
     * 解析 tus 单文件最大上传大小。
     *
     * @param   maxUploadSize
     *          原始配置值
     * @return  归一化后的最大上传大小
     */
    public static Long resolveMaxUploadSize(Long maxUploadSize) {
        if (maxUploadSize == null || maxUploadSize <= 0) {
            return TusUploadConstant.DEFAULT_MAX_UPLOAD_SIZE;
        }
        return maxUploadSize;
    }

    /**
     * 根据传入的配置刷新 tus 服务。
     * <p>
     * 如果配置未变化，则跳过刷新以避免中断正在进行的上传。
     *
     * @param   storagePath
     *          tus 缓存存储路径
     *
     * @param   uploadExpiration
     *          上传会话过期时间（毫秒）
     *
     * @param   maxUploadSize
     *          单文件最大上传大小（字节）
     */
    public synchronized void refresh(String storagePath, Long uploadExpiration, Long maxUploadSize) {
        String normalizedStoragePath = resolveStoragePath(storagePath);
        Long normalizedUploadExpiration = resolveUploadExpiration(uploadExpiration);
        Long normalizedMaxUploadSize = resolveMaxUploadSize(maxUploadSize);

        // 配置未变化时跳过刷新
        if (tusFileUploadService != null &&
            Objects.equals(normalizedStoragePath, currentStoragePath) &&
            Objects.equals(normalizedUploadExpiration, currentUploadExpiration) &&
            Objects.equals(normalizedMaxUploadSize, currentMaxUploadSize)) {
            if (log.isDebugEnabled()) {
                log.debug("tus 配置未变化，跳过刷新");
            }
            return;
        }

        String uploadUri = TusUploadConstant.DEFAULT_UPLOAD_URI;
        boolean storagePathChanged = !Objects.equals(normalizedStoragePath, currentStoragePath);

        // 如果存在旧实例且存储路径发生变化，记录警告
        if (tusFileUploadService != null && storagePathChanged) {
            log.warn("tus 存储路径变更，正在进行的上传可能受影响。旧路径: {}，新路径: {}",
                    currentStoragePath, normalizedStoragePath);
        }

        // POST 携带数据不经过 PATCH 的上传限速包装，因此关闭 creation-with-upload；
        // 跨域响应头统一由 CorsFilter 设置，tus 自带的 cors 扩展会覆盖其中的 Expose-Headers。
        // 缓存数据在上传完成后转存到存储源，每个 PATCH 不再单独落盘；断电丢失的字节由 tus 按实际写入长度让客户端续传。
        // 已完成的会话转存后即删除，只有转存期间进程退出等情况会残留，因此同样按过期时间清理。
        tusFileUploadService = new ZFileTusFileUploadService()
                .withStoragePath(normalizedStoragePath)
                .withThreadLocalCache(true)
                .withUploadUri(uploadUri)
                .withUploadExpirationPeriod(normalizedUploadExpiration)
                .withMaxUploadSize(normalizedMaxUploadSize)
                .withUploadDataSync(false)
                .withCompletedUploadExpiration(true)
                .withUploadLockWaitTimeout(TusUploadConstant.UPLOAD_LOCK_WAIT_TIMEOUT)
                .disableTusExtension("creation-with-upload")
                .disableTusExtension("cors");

        currentStoragePath = normalizedStoragePath;
        currentUploadExpiration = normalizedUploadExpiration;
        currentMaxUploadSize = normalizedMaxUploadSize;

        log.info("tus 服务已刷新，端点: {}，缓存路径: {}，过期时间: {}，最大上传大小: {}",
                uploadUri, normalizedStoragePath, DateUtils.formatDuration(normalizedUploadExpiration),
                DataSizeUtil.format(normalizedMaxUploadSize));

        if (storagePathChanged) {
            logUnavailableStorage(TusStorageInspector.inspect(storagePath));
        }
    }

    private void logUnavailableStorage(TusStorageStatusResult storageStatus) {
        if (storageStatus.available()) {
            return;
        }
        String suggestion = storageStatus.usingDefault()
                ? "请在后台「上传设置」中配置运行账户可写的缓存路径"
                : "请在后台「上传设置」中改用运行账户可写的缓存路径，或清空缓存路径以使用默认目录 "
                        + storageStatus.defaultStoragePath();
        log.error("tus 上传缓存目录不可用，本地及代理上传将失败。路径: {}，运行账户: {}，原因: {}。{}",
                storageStatus.storagePath(), storageStatus.runAsUser(), storageStatus.reason(), suggestion);
    }

    /**
     * 清理过期 tus 会话。
     */
    public void cleanup() {
        TusFileUploadService service = tusFileUploadService;
        if (service == null) {
            return;
        }
        try {
            service.cleanup();
        } catch (Exception e) {
            log.warn("清理过期 tus 会话失败", e);
        }
    }

}