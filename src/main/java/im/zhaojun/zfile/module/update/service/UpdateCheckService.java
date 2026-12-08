package im.zhaojun.zfile.module.update.service;

import cn.hutool.core.util.StrUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.ExceptionMessageUtils;
import im.zhaojun.zfile.module.monitor.service.BuildInfoProvider;
import im.zhaojun.zfile.module.update.client.UpdateMetadataClient;
import im.zhaojun.zfile.module.update.config.UpdateCheckProperties;
import im.zhaojun.zfile.module.update.model.UpdateCheckResult;
import im.zhaojun.zfile.module.update.model.UpdateMetadata;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * 更新检测服务.
 *
 * @author zhaojun
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UpdateCheckService {

    private static final int SUPPORTED_SCHEMA_VERSION = 1;

    private static final String UNKNOWN_VERSION = "unknown";

    private static final Duration CACHE_TTL = Duration.ofMinutes(30);

    private final UpdateMetadataClient updateMetadataClient;

    private final UpdateCheckProperties updateCheckProperties;

    private final BuildInfoProvider buildInfoProvider;

    private final Clock clock;

    private final Object cacheLock = new Object();

    private volatile CachedMetadata cachedMetadata;

    /**
     * 获取当前运行版本与文档站最新版本的比较结果.
     *
     * @return  更新检测结果
     */
    public UpdateCheckResult checkUpdate() {
        UpdateMetadata metadata = getMetadata();
        String currentVersion = buildInfoProvider.get().getVersion();
        boolean comparable = currentVersion != null && !UNKNOWN_VERSION.equalsIgnoreCase(currentVersion);
        boolean updateAvailable = false;
        boolean currentVersionAhead = false;
        if (comparable) {
            try {
                int compared = SemanticVersionComparator.compare(metadata.getLatestVersion(), currentVersion);
                updateAvailable = compared > 0;
                currentVersionAhead = compared < 0;
            } catch (IllegalArgumentException e) {
                comparable = false;
                log.warn("更新版本比较失败: currentVersion={}, latestVersion={}, reason={}",
                        currentVersion, metadata.getLatestVersion(), e.getMessage());
            }
        }

        UpdateCheckResult result = new UpdateCheckResult();
        result.setUpdateAvailable(updateAvailable);
        result.setVersionComparable(comparable);
        result.setCurrentVersionAhead(currentVersionAhead);
        result.setCurrentVersion(currentVersion);
        result.setLatestVersion(metadata.getLatestVersion());
        result.setReleaseDate(metadata.getReleaseDate());
        result.setTitle(metadata.getTitle());
        result.setSummary(metadata.getSummary());
        result.setChangelogUrl(metadata.getChangelogUrl());
        result.setDownloadUrl(metadata.getDownloadUrl());
        result.setSections(metadata.getSections() == null ? List.of() : metadata.getSections());
        return result;
    }

    private UpdateMetadata getMetadata() {
        URI metadataUri = updateCheckProperties.getMetadataUri();
        Instant now = clock.instant();
        CachedMetadata current = cachedMetadata;
        if (current != null && now.isBefore(current.expiresAt())) {
            return current.metadata();
        }

        synchronized (cacheLock) {
            current = cachedMetadata;
            now = clock.instant();
            if (current != null && now.isBefore(current.expiresAt())) {
                return current.metadata();
            }
            try {
                UpdateMetadata loaded = updateMetadataClient.fetch(metadataUri);
                validate(loaded);
                cachedMetadata = new CachedMetadata(loaded, now.plus(CACHE_TTL));
                return loaded;
            } catch (Exception e) {
                log.warn("获取更新元数据失败: url={}, reason={}", metadataUri, e.getMessage());
                throw new BizException(ErrorCode.BIZ_ADMIN_ERROR, "检测更新失败: " + safeMessage(e), e);
            }
        }
    }

    private void validate(UpdateMetadata metadata) {
        if (metadata == null) {
            throw new IllegalStateException("元数据为空");
        }
        if (!Integer.valueOf(SUPPORTED_SCHEMA_VERSION).equals(metadata.getSchemaVersion())) {
            throw new IllegalStateException("不支持的元数据协议版本: " + metadata.getSchemaVersion());
        }
        if (metadata.getLatestVersion() == null || metadata.getLatestVersion().isBlank()) {
            throw new IllegalStateException("元数据缺少 latestVersion");
        }
        SemanticVersionComparator.validate(metadata.getLatestVersion());
    }

    private String safeMessage(Exception exception) {
        return StrUtil.subPre(ExceptionMessageUtils.messageOrTypeName(exception), 160);
    }

    private record CachedMetadata(UpdateMetadata metadata, Instant expiresAt) {
    }

}