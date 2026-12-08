package im.zhaojun.zfile.module.storage.tus;

import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 定时清理过期的 tus 上传会话。
 *
 * @author zhaojun
 */
@Slf4j
@Component
public class TusUploadCleanupTask {

    @Resource
    private TusUploadServiceManager tusUploadServiceManager;

    @Scheduled(
            fixedDelay = TusUploadConstant.CLEANUP_INTERVAL_MS,
            initialDelay = TusUploadConstant.CLEANUP_INITIAL_DELAY_MS
    )
    public void cleanExpiredUploads() {
        if (log.isDebugEnabled()) {
            log.debug("开始清理过期 tus 上传会话");
        }
        tusUploadServiceManager.cleanup();
        if (log.isDebugEnabled()) {
            log.debug("清理过期 tus 上传会话完成");
        }
    }

}