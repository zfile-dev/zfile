package im.zhaojun.zfile.module.telemetry.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.config.datasource.DatabaseType;
import im.zhaojun.zfile.core.edition.ProductEdition;
import im.zhaojun.zfile.core.util.container.ContainerEnvDetector;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.link.mapper.ShortLinkMapper;
import im.zhaojun.zfile.module.log.mapper.DownloadLogMapper;
import im.zhaojun.zfile.module.log.model.entity.DownloadLog;
import im.zhaojun.zfile.module.monitor.model.result.BuildInfoResult;
import im.zhaojun.zfile.module.monitor.model.result.MonitorTrendPoint;
import im.zhaojun.zfile.module.monitor.model.result.SystemMonitorResult;
import im.zhaojun.zfile.module.monitor.scheduler.MonitorDataCollector;
import im.zhaojun.zfile.module.monitor.service.BuildInfoProvider;
import im.zhaojun.zfile.module.monitor.service.SystemMonitorService;
import im.zhaojun.zfile.module.share.mapper.ShareLinkMapper;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceMapper;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 构建匿名使用统计快照。
 *
 * @author zhaojun
 */
@Service
public class TelemetrySnapshotService {

    private static final int SCHEMA_VERSION = 2;

    private static final long DAY_MILLIS = 24L * 60L * 60L * 1000L;

    private final ProductEdition productEdition;

    private final TelemetryInstallIdStore installIdStore;

    private final BuildInfoProvider buildInfoProvider;

    private final SystemMonitorService systemMonitorService;

    private final MonitorDataCollector monitorDataCollector;

    private final ContainerEnvDetector containerEnvDetector;

    private final StorageSourceMapper storageSourceMapper;

    private final UserMapper userMapper;

    private final ShareLinkMapper shareLinkMapper;

    private final ShortLinkMapper shortLinkMapper;

    private final DownloadLogMapper downloadLogMapper;

    private final String datasourceUrl;

    public TelemetrySnapshotService(ProductEdition productEdition,
                                    TelemetryInstallIdStore installIdStore,
                                    BuildInfoProvider buildInfoProvider,
                                    SystemMonitorService systemMonitorService,
                                    MonitorDataCollector monitorDataCollector,
                                    ContainerEnvDetector containerEnvDetector,
                                    StorageSourceMapper storageSourceMapper,
                                    UserMapper userMapper,
                                    ShareLinkMapper shareLinkMapper,
                                    ShortLinkMapper shortLinkMapper,
                                    DownloadLogMapper downloadLogMapper,
                                    @Value("${spring.datasource.url:}") String datasourceUrl) {
        this.productEdition = productEdition;
        this.installIdStore = installIdStore;
        this.buildInfoProvider = buildInfoProvider;
        this.systemMonitorService = systemMonitorService;
        this.monitorDataCollector = monitorDataCollector;
        this.containerEnvDetector = containerEnvDetector;
        this.storageSourceMapper = storageSourceMapper;
        this.userMapper = userMapper;
        this.shareLinkMapper = shareLinkMapper;
        this.shortLinkMapper = shortLinkMapper;
        this.downloadLogMapper = downloadLogMapper;
        this.datasourceUrl = datasourceUrl;
    }

    /**
     * 构建不包含用户内容和网络身份信息的匿名统计快照。
     *
     * @param   sessionId
     *          本次进程会话标识
     * @return  JSON 快照
     */
    public ObjectNode buildSnapshot(String sessionId) {
        ObjectNode root = JsonUtil.createObject();
        root.put("schemaVersion", SCHEMA_VERSION);
        root.put("installId", installIdStore.getInstallId());
        root.put("sessionId", sessionId);
        root.put("reportedAt", System.currentTimeMillis());

        SystemMonitorResult monitor = systemMonitorService.getMonitorInfo();
        appendApp(root.putObject("app"), monitor);
        appendRuntime(root.putObject("runtime"), monitor);
        appendResources(root.putObject("resources"));
        appendUsage(root.putObject("usage"));
        return root;
    }

    private void appendApp(ObjectNode app, SystemMonitorResult monitor) {
        BuildInfoResult buildInfo = buildInfoProvider.get();
        app.put("version", buildInfo.getVersion());
        app.put("edition", productEdition.telemetryName());
        app.put("licenseConfigured", productEdition.telemetryLicenseConfigured());
        app.put("distribution", resolveDistribution());
        if (monitor.getProcess() != null && monitor.getProcess().getAppUptime() != null) {
            app.put("uptimeSec", monitor.getProcess().getAppUptime());
        }
    }

    private void appendRuntime(ObjectNode runtime, SystemMonitorResult monitor) {
        boolean nativeImage = System.getProperty("org.graalvm.nativeimage.imagecode") != null;
        runtime.put("osFamily", normalizeOsFamily(System.getProperty("os.name")));
        runtime.put("osArch", safeValue(System.getProperty("os.arch"), "unknown"));
        runtime.put("javaMajor", resolveJavaMajor());
        runtime.put("nativeImage", nativeImage);
        runtime.put("containerized", containerEnvDetector.isInContainer());
        runtime.put("containerRuntime", containerEnvDetector.getRuntime());
        runtime.put("databaseType", resolveDatabaseType(datasourceUrl));

        if (monitor.getSystem() != null) {
            runtime.put("cpuCoresBucket", bucketCpuCores(monitor.getSystem().getCpuCores()));
            runtime.put("memoryBucket", bucketBytes(monitor.getSystem().getTotalMemory()));
        }
    }

    private void appendResources(ObjectNode resources) {
        var memorySamples = resources.putArray("memorySamples");
        for (var sample : monitorDataCollector.getProcessMemorySamples()) {
            ObjectNode item = memorySamples.addObject();
            item.put("statDate", sample.statDate());
            item.put("sampleCount", sample.sampleCount());
            item.put("processRssByteSum", sample.processRssByteSum());
        }
        List<MonitorTrendPoint> points = monitorDataCollector.getHistoryTrend();
        if (points.isEmpty()) {
            points = monitorDataCollector.getRecentTrend();
        }
        if (points.isEmpty()) {
            return;
        }

        resources.put("sampleCount", points.size());
        resources.put("processCpuAvg", round1(average(points, Metric.PROCESS_CPU)));
        resources.put("processCpuP95", round1(percentile(points, Metric.PROCESS_CPU, 0.95)));
        resources.put("systemCpuAvg", round1(average(points, Metric.SYSTEM_CPU)));
        resources.put("systemMemoryAvg", round1(average(points, Metric.SYSTEM_MEMORY)));
        resources.put("processRssAvgBucket", bucketBytes(Math.round(average(points, Metric.PROCESS_MEMORY))));
        resources.put("processRssP95Bucket", bucketBytes(Math.round(percentile(points, Metric.PROCESS_MEMORY, 0.95))));
    }

    private void appendUsage(ObjectNode usage) {
        List<StorageSource> storageSources = storageSourceMapper.selectList(
                Wrappers.<StorageSource>lambdaQuery().select(
                        StorageSource::getType, StorageSource::getEnable, StorageSource::getSearchEnable));

        long enabledStorageCount = storageSources.stream().filter(source -> Boolean.TRUE.equals(source.getEnable())).count();
        long searchEnabledCount = storageSources.stream().filter(source -> Boolean.TRUE.equals(source.getSearchEnable())).count();
        Map<String, Integer> storageTypes = new LinkedHashMap<>();
        for (StorageSource storageSource : storageSources) {
            if (storageSource.getType() != null) {
                storageTypes.merge(storageSource.getType().getKey(), 1, Integer::sum);
            }
        }

        long userCount = safeCount(userMapper.selectCount(null));
        long shareCount = safeCount(shareLinkMapper.selectCount(null));
        long shortLinkCount = safeCount(shortLinkMapper.selectCount(null));
        long downloadCount = safeCount(downloadLogMapper.selectCount(
                Wrappers.<DownloadLog>lambdaQuery().ge(
                        DownloadLog::getCreateTime, new Date(System.currentTimeMillis() - DAY_MILLIS))));

        usage.put("storageCountBucket", bucketCount(storageSources.size()));
        usage.put("enabledStorageCountBucket", bucketCount(enabledStorageCount));
        usage.put("userCountBucket", bucketCount(userCount));
        usage.put("shareCountBucket", bucketCount(shareCount));
        usage.put("shortLinkCountBucket", bucketCount(shortLinkCount));
        usage.put("downloadCountBucket24h", bucketActivityCount(downloadCount));

        ObjectNode storageTypesNode = usage.putObject("storageTypes");
        storageTypes.forEach(storageTypesNode::put);
        ObjectNode features = usage.putObject("features");
        features.put("searchEnabled", searchEnabledCount > 0);
        features.put("shareUsed", shareCount > 0);
        features.put("shortLinkUsed", shortLinkCount > 0);
    }

    private String resolveDistribution() {
        boolean nativeImage = System.getProperty("org.graalvm.nativeimage.imagecode") != null;
        if (containerEnvDetector.isInContainer()) {
            return nativeImage ? "container-native" : "container-jvm";
        }
        return nativeImage ? "native" : "jar";
    }

    static String resolveDatabaseType(String url) {
        return DatabaseType.fromJdbcUrl(url).map(DatabaseType::getId).orElse("unknown");
    }

    static String bucketCount(long count) {
        if (count <= 0) {
            return "0";
        }
        if (count == 1) {
            return "1";
        }
        if (count <= 5) {
            return "2-5";
        }
        if (count <= 20) {
            return "6-20";
        }
        if (count <= 100) {
            return "21-100";
        }
        return "100+";
    }

    static String bucketActivityCount(long count) {
        if (count <= 0) {
            return "0";
        }
        if (count < 10) {
            return "1-9";
        }
        if (count < 100) {
            return "10-99";
        }
        if (count < 1_000) {
            return "100-999";
        }
        if (count < 10_000) {
            return "1000-9999";
        }
        return "10000+";
    }

    static String bucketBytes(Long bytes) {
        if (bytes == null || bytes <= 0) {
            return "unknown";
        }
        long gib = 1024L * 1024L * 1024L;
        if (bytes < gib) {
            return "<1G";
        }
        if (bytes < 2 * gib) {
            return "1-2G";
        }
        if (bytes < 4 * gib) {
            return "2-4G";
        }
        if (bytes < 8 * gib) {
            return "4-8G";
        }
        if (bytes < 16 * gib) {
            return "8-16G";
        }
        return "16G+";
    }

    private static String bucketCpuCores(Integer cores) {
        if (cores == null || cores <= 0) {
            return "unknown";
        }
        if (cores <= 2) {
            return "1-2";
        }
        if (cores <= 4) {
            return "3-4";
        }
        if (cores <= 8) {
            return "5-8";
        }
        if (cores <= 16) {
            return "9-16";
        }
        return "16+";
    }

    private static String normalizeOsFamily(String osName) {
        String normalized = safeValue(osName, "unknown").toLowerCase();
        if (normalized.contains("linux")) {
            return "linux";
        }
        if (normalized.contains("windows")) {
            return "windows";
        }
        if (normalized.contains("mac") || normalized.contains("darwin")) {
            return "macos";
        }
        return "other";
    }

    private static int resolveJavaMajor() {
        String version = safeValue(System.getProperty("java.specification.version"), "0");
        try {
            if (version.startsWith("1.")) {
                return Integer.parseInt(version.substring(2));
            }
            int dot = version.indexOf('.');
            return Integer.parseInt(dot < 0 ? version : version.substring(0, dot));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static long safeCount(Long count) {
        return count == null ? 0L : count;
    }

    private static String safeValue(String value, String defaultValue) {
        return value == null || value.trim().isEmpty() ? defaultValue : value.trim();
    }

    private static double average(List<MonitorTrendPoint> points, Metric metric) {
        return points.stream().map(metric::value).filter(java.util.Objects::nonNull)
                .mapToDouble(Number::doubleValue).average().orElse(0.0);
    }

    private static double percentile(List<MonitorTrendPoint> points, Metric metric, double percentile) {
        List<Double> values = new ArrayList<>();
        for (MonitorTrendPoint point : points) {
            Number value = metric.value(point);
            if (value != null) {
                values.add(value.doubleValue());
            }
        }
        if (values.isEmpty()) {
            return 0.0;
        }
        values.sort(Comparator.naturalOrder());
        int index = (int) Math.ceil(percentile * values.size()) - 1;
        return values.get(Math.max(0, Math.min(index, values.size() - 1)));
    }

    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private enum Metric {

        PROCESS_CPU {
            @Override
            Number value(MonitorTrendPoint point) {
                return point.getProcessCpuUsage();
            }
        },

        SYSTEM_CPU {
            @Override
            Number value(MonitorTrendPoint point) {
                return point.getCpuUsage();
            }
        },

        SYSTEM_MEMORY {
            @Override
            Number value(MonitorTrendPoint point) {
                return point.getMemoryUsage();
            }
        },

        PROCESS_MEMORY {
            @Override
            Number value(MonitorTrendPoint point) {
                return point.getProcessMemory();
            }
        };

        abstract Number value(MonitorTrendPoint point);

    }

}