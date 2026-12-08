package im.zhaojun.zfile.module.telemetry.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.util.container.ContainerEnvDetector;
import im.zhaojun.zfile.module.link.mapper.ShortLinkMapper;
import im.zhaojun.zfile.module.log.mapper.DownloadLogMapper;
import im.zhaojun.zfile.module.monitor.model.result.BuildInfoResult;
import im.zhaojun.zfile.module.monitor.model.result.MonitorTrendPoint;
import im.zhaojun.zfile.module.monitor.model.result.ProcessInfoResult;
import im.zhaojun.zfile.module.monitor.model.result.SystemInfoResult;
import im.zhaojun.zfile.module.monitor.model.result.SystemMonitorResult;
import im.zhaojun.zfile.module.monitor.scheduler.MonitorDataCollector;
import im.zhaojun.zfile.module.monitor.scheduler.ProcessMemorySamples;
import im.zhaojun.zfile.module.monitor.service.BuildInfoProvider;
import im.zhaojun.zfile.module.monitor.service.SystemMonitorService;
import im.zhaojun.zfile.module.share.mapper.ShareLinkMapper;
import im.zhaojun.zfile.module.storage.mapper.StorageSourceMapper;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import im.zhaojun.zfile.module.log.model.entity.DownloadLog;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("匿名使用统计快照")
class TelemetrySnapshotServiceTest {

    private static final long GIB = 1024L * 1024L * 1024L;

    @Mock
    private TelemetryInstallIdStore installIdStore;

    @Mock
    private BuildInfoProvider buildInfoProvider;

    @Mock
    private SystemMonitorService systemMonitorService;

    @Mock
    private MonitorDataCollector monitorDataCollector;

    @Mock
    private ContainerEnvDetector containerEnvDetector;

    @Mock
    private StorageSourceMapper storageSourceMapper;

    @Mock
    private UserMapper userMapper;

    @Mock
    private ShareLinkMapper shareLinkMapper;

    @Mock
    private ShortLinkMapper shortLinkMapper;

    @Mock
    private DownloadLogMapper downloadLogMapper;

    private TelemetrySnapshotService service;

    private SystemMonitorResult monitor;

    private String originalOsName;

    private String originalJavaSpec;

    @BeforeEach
    void setUp() {
        originalOsName = System.getProperty("os.name");
        originalJavaSpec = System.getProperty("java.specification.version");
        service = new TelemetrySnapshotService(() -> "test-edition", installIdStore, buildInfoProvider,
                systemMonitorService, monitorDataCollector, containerEnvDetector, storageSourceMapper, userMapper,
                shareLinkMapper, shortLinkMapper, downloadLogMapper, "jdbc:mysql://db.internal:3306/zfile");
    }

    @BeforeAll
    static void initTableInfo() {
        ensureTableInfo(StorageSource.class);
        ensureTableInfo(DownloadLog.class);
    }

    private static synchronized void ensureTableInfo(Class<?> entityClass) {
        if (TableInfoHelper.getTableInfo(entityClass) == null) {
            TableInfoHelper.initTableInfo(
                    new MapperBuilderAssistant(new MybatisConfiguration(), ""), entityClass);
        }
    }

    private void stubCollaborators() {
        monitor = new SystemMonitorResult();
        BuildInfoResult buildInfo = new BuildInfoResult();
        buildInfo.setVersion("5.0.1");
        when(installIdStore.getInstallId()).thenReturn("install-1");
        when(buildInfoProvider.get()).thenReturn(buildInfo);
        when(systemMonitorService.getMonitorInfo()).thenReturn(monitor);
        when(monitorDataCollector.getHistoryTrend()).thenReturn(List.of());
        when(storageSourceMapper.selectList(any())).thenReturn(List.of());
        when(userMapper.selectCount(isNull())).thenReturn(0L);
        when(shareLinkMapper.selectCount(isNull())).thenReturn(0L);
        when(shortLinkMapper.selectCount(isNull())).thenReturn(0L);
        when(downloadLogMapper.selectCount(any())).thenReturn(0L);
    }

    @AfterEach
    void restoreSystemProperties() {
        restore("os.name", originalOsName);
        restore("java.specification.version", originalJavaSpec);
    }

    private static void restore(String key, String value) {
        if (value == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, value);
        }
    }

    private static MonitorTrendPoint point(Double processCpu, Double cpu, Double memory, Long processMemory) {
        MonitorTrendPoint point = new MonitorTrendPoint();
        point.setProcessCpuUsage(processCpu);
        point.setCpuUsage(cpu);
        point.setMemoryUsage(memory);
        point.setProcessMemory(processMemory);
        return point;
    }

    private static StorageSource source(StorageTypeEnum type, Boolean enable, Boolean searchEnable) {
        StorageSource source = new StorageSource();
        source.setType(type);
        source.setEnable(enable);
        source.setSearchEnable(searchEnable);
        source.setName("private-name");
        return source;
    }

    @Nested
    @DisplayName("统计档位")
    class BucketTests {

        @ParameterizedTest
        @CsvSource({"-3,0", "0,0", "1,1", "2,2-5", "5,2-5", "6,6-20", "20,6-20", "21,21-100", "100,21-100",
                "101,100+"})
        @DisplayName("数量按匿名档位归类")
        void bucketCount_valuesUseExpectedRanges(long count, String expected) {
            assertEquals(expected, TelemetrySnapshotService.bucketCount(count));
        }

        @ParameterizedTest
        @CsvSource({"-1,0", "0,0", "1,1-9", "9,1-9", "10,10-99", "99,10-99", "100,100-999", "999,100-999",
                "1000,1000-9999", "9999,1000-9999", "10000,10000+"})
        @DisplayName("活跃度计数按匿名档位归类")
        void bucketActivityCount_valuesUseExpectedRanges(long count, String expected) {
            assertEquals(expected, TelemetrySnapshotService.bucketActivityCount(count));
        }

        @Test
        @DisplayName("字节数按 GiB 档位归类，非正数和空值为 unknown")
        void bucketBytes_valuesUseExpectedRanges() {
            assertEquals("unknown", TelemetrySnapshotService.bucketBytes(null));
            assertEquals("unknown", TelemetrySnapshotService.bucketBytes(0L));
            assertEquals("unknown", TelemetrySnapshotService.bucketBytes(-1L));
            assertEquals("<1G", TelemetrySnapshotService.bucketBytes(1L));
            assertEquals("<1G", TelemetrySnapshotService.bucketBytes(GIB - 1));
            assertEquals("1-2G", TelemetrySnapshotService.bucketBytes(GIB));
            assertEquals("2-4G", TelemetrySnapshotService.bucketBytes(2 * GIB));
            assertEquals("4-8G", TelemetrySnapshotService.bucketBytes(4 * GIB));
            assertEquals("8-16G", TelemetrySnapshotService.bucketBytes(8 * GIB));
            assertEquals("8-16G", TelemetrySnapshotService.bucketBytes(16 * GIB - 1));
            assertEquals("16G+", TelemetrySnapshotService.bucketBytes(16 * GIB));
        }

        @Test
        @DisplayName("数据库连接串只上报数据库类型 id，无法识别时为 unknown")
        void resolveDatabaseType_reportsTypeIdOnly() {
            assertEquals("sqlite", TelemetrySnapshotService.resolveDatabaseType("jdbc:sqlite:/secret/path/zfile"));
            assertEquals("unknown", TelemetrySnapshotService.resolveDatabaseType("jdbc:other:value"));
        }

    }

    @Nested
    @DisplayName("快照头部与应用信息")
    class HeaderTests {

        @BeforeEach
        void stubDefaults() {
            stubCollaborators();
        }

        @Test
        @DisplayName("快照包含版本、安装标识、会话标识和上报时间")
        void buildSnapshot_headerFields() {
            long before = System.currentTimeMillis();

            ObjectNode snapshot = service.buildSnapshot("session-9");

            assertEquals(2, snapshot.get("schemaVersion").asInt());
            assertEquals("install-1", snapshot.get("installId").asText());
            assertEquals("session-9", snapshot.get("sessionId").asText());
            assertTrue(snapshot.get("reportedAt").asLong() >= before);
            assertEquals("5.0.1", snapshot.at("/app/version").asText());
        }

        @Test
        @DisplayName("版本类型使用构建期产品版本")
        void buildSnapshot_defaultEdition() {
            when(containerEnvDetector.isInContainer()).thenReturn(false);
            when(containerEnvDetector.getRuntime()).thenReturn(null);

            assertEquals("test-edition", service.buildSnapshot("s").at("/app/edition").asText());
        }

        @Test
        @DisplayName("进程信息存在时写入运行时长，缺失时省略")
        void buildSnapshot_uptimeOnlyWhenKnown() {
            when(containerEnvDetector.isInContainer()).thenReturn(false);
            when(containerEnvDetector.getRuntime()).thenReturn(null);
            assertFalse(service.buildSnapshot("s").at("/app").has("uptimeSec"));

            ProcessInfoResult process = new ProcessInfoResult();
            monitor.setProcess(process);
            assertFalse(service.buildSnapshot("s").at("/app").has("uptimeSec"));

            process.setAppUptime(3600L);
            assertEquals(3600L, service.buildSnapshot("s").at("/app/uptimeSec").asLong());
        }

    }

    @Nested
    @DisplayName("运行环境")
    class RuntimeTests {

        @BeforeEach
        void stubDefaults() {
            stubCollaborators();
        }

        @ParameterizedTest
        @CsvSource({"true,container-jvm", "false,jar"})
        @DisplayName("分发形态由容器环境决定")
        void buildSnapshot_distribution(boolean inContainer, String expected) {
            Assumptions.assumeTrue(System.getProperty("org.graalvm.nativeimage.imagecode") == null);
            when(containerEnvDetector.isInContainer()).thenReturn(inContainer);
            when(containerEnvDetector.getRuntime()).thenReturn(inContainer ? "docker" : null);

            ObjectNode snapshot = service.buildSnapshot("s");

            assertEquals(expected, snapshot.at("/app/distribution").asText());
            assertEquals(inContainer, snapshot.at("/runtime/containerized").asBoolean());
            assertFalse(snapshot.at("/runtime/nativeImage").asBoolean());
            assertEquals(inContainer, snapshot.at("/runtime/containerRuntime").asText().equals("docker"));
            assertEquals("mysql", snapshot.at("/runtime/databaseType").asText());
        }

        @ParameterizedTest
        @CsvSource(nullValues = "null", value = {
                "Linux,linux", "Windows 11,windows", "Mac OS X,macos", "Darwin,macos", "FreeBSD,other",
                "'  ',other", "null,other"})
        @DisplayName("操作系统名称归一为系统族")
        void buildSnapshot_osFamily(String osName, String expected) {
            if (osName == null) {
                System.clearProperty("os.name");
            } else {
                System.setProperty("os.name", osName);
            }
            when(containerEnvDetector.isInContainer()).thenReturn(false);
            when(containerEnvDetector.getRuntime()).thenReturn(null);

            String family = service.buildSnapshot("s").at("/runtime/osFamily").asText();

            // 空白名称归一为 unknown 后落入 other
            assertEquals(expected, family);
        }

        @ParameterizedTest
        @CsvSource(nullValues = "null", value = {"1.8,8", "17,17", "21.0.2,21", "abc,0", "1.x,0", "null,0"})
        @DisplayName("Java 规范版本解析为主版本号")
        void buildSnapshot_javaMajor(String spec, int expected) {
            if (spec == null) {
                System.clearProperty("java.specification.version");
            } else {
                System.setProperty("java.specification.version", spec);
            }
            when(containerEnvDetector.isInContainer()).thenReturn(false);
            when(containerEnvDetector.getRuntime()).thenReturn(null);

            assertEquals(expected, service.buildSnapshot("s").at("/runtime/javaMajor").asInt());
        }

        @ParameterizedTest
        @CsvSource({"0,unknown", "-1,unknown", "1,1-2", "2,1-2", "3,3-4", "4,3-4", "5,5-8", "8,5-8", "9,9-16",
                "16,9-16", "17,16+"})
        @DisplayName("CPU 核数按档位上报")
        void buildSnapshot_cpuCoresBucket(int cores, String expected) {
            SystemInfoResult system = new SystemInfoResult();
            system.setCpuCores(cores);
            system.setTotalMemory(3 * GIB);
            monitor.setSystem(system);
            when(containerEnvDetector.isInContainer()).thenReturn(false);
            when(containerEnvDetector.getRuntime()).thenReturn(null);

            ObjectNode runtime = (ObjectNode) service.buildSnapshot("s").get("runtime");

            assertEquals(expected, runtime.get("cpuCoresBucket").asText());
            assertEquals("2-4G", runtime.get("memoryBucket").asText());
        }

        @Test
        @DisplayName("核数未知时为 unknown，系统信息缺失时不输出硬件字段")
        void buildSnapshot_hardwareFieldsOptional() {
            when(containerEnvDetector.isInContainer()).thenReturn(false);
            when(containerEnvDetector.getRuntime()).thenReturn(null);
            assertFalse(service.buildSnapshot("s").get("runtime").has("cpuCoresBucket"));

            monitor.setSystem(new SystemInfoResult());
            JsonNode runtime = service.buildSnapshot("s").get("runtime");

            assertEquals("unknown", runtime.get("cpuCoresBucket").asText());
            assertEquals("unknown", runtime.get("memoryBucket").asText());
        }

    }

    @Nested
    @DisplayName("资源统计")
    class ResourceTests {

        @BeforeEach
        void stubContainer() {
            stubCollaborators();
            when(containerEnvDetector.isInContainer()).thenReturn(false);
            when(containerEnvDetector.getRuntime()).thenReturn(null);
        }

        @Test
        @DisplayName("没有任何采样点时不输出统计字段")
        void buildSnapshot_noSamples() {
            JsonNode resources = service.buildSnapshot("s").get("resources");
            assertTrue(resources.get("memorySamples").isEmpty());
            assertFalse(resources.has("processCpuAvg"));
        }

        @Test
        @DisplayName("按日上报进程内存采样的精确合计，并上报授权配置状态")
        void buildSnapshot_reportsExactDailyMemoryAndConfigurationState() {
            ProcessMemorySamples samples = new ProcessMemorySamples();
            samples.add(java.time.Instant.parse("2026-11-13T00:00:00Z").toEpochMilli(), 104857601L);
            samples.add(java.time.Instant.parse("2026-11-13T00:00:05Z").toEpochMilli(), 314572803L);
            when(monitorDataCollector.getProcessMemorySamples()).thenReturn(samples.snapshot());

            JsonNode snapshot = service.buildSnapshot("s");

            assertEquals("2026-11-13", snapshot.at("/resources/memorySamples/0/statDate").asText());
            assertEquals(2, snapshot.at("/resources/memorySamples/0/sampleCount").asInt());
            assertEquals(419430404L, snapshot.at("/resources/memorySamples/0/processRssByteSum").asLong());
            assertTrue(snapshot.at("/app/licenseConfigured").isBoolean());
            assertFalse(snapshot.at("/app/licenseConfigured").asBoolean());
        }

        @Test
        @DisplayName("历史趋势为空时回退到近期趋势")
        void buildSnapshot_fallsBackToRecentTrend() {
            when(monitorDataCollector.getRecentTrend()).thenReturn(List.of(point(10.0, 20.0, 30.0, 3 * GIB)));

            JsonNode resources = service.buildSnapshot("s").get("resources");

            assertEquals(1, resources.get("sampleCount").asInt());
            assertEquals(10.0, resources.get("processCpuAvg").asDouble());
        }

        @Test
        @DisplayName("历史趋势存在时不读取近期趋势，均值保留一位小数且 P95 取向上取整位次")
        void buildSnapshot_aggregatesHistoryTrend() {
            List<MonitorTrendPoint> points = new ArrayList<>();
            for (int i = 1; i <= 20; i++) {
                points.add(point((double) i, i * 0.55, 50.0, i * GIB));
            }
            // 缺失指标不参与均值和分位数
            points.add(point(null, null, null, null));
            when(monitorDataCollector.getHistoryTrend()).thenReturn(points);

            JsonNode resources = service.buildSnapshot("s").get("resources");

            assertEquals(21, resources.get("sampleCount").asInt());
            assertEquals(10.5, resources.get("processCpuAvg").asDouble());
            assertEquals(19.0, resources.get("processCpuP95").asDouble());
            assertEquals(5.8, resources.get("systemCpuAvg").asDouble());
            assertEquals(50.0, resources.get("systemMemoryAvg").asDouble());
            assertEquals("8-16G", resources.get("processRssAvgBucket").asText());
            assertEquals("16G+", resources.get("processRssP95Bucket").asText());
        }

        @Test
        @DisplayName("采样点指标全部缺失时统计值为 0 且内存档位为 unknown")
        void buildSnapshot_allMetricsMissing() {
            when(monitorDataCollector.getHistoryTrend()).thenReturn(List.of(point(null, null, null, null)));

            JsonNode resources = service.buildSnapshot("s").get("resources");

            assertEquals(0.0, resources.get("processCpuAvg").asDouble());
            assertEquals(0.0, resources.get("processCpuP95").asDouble());
            assertEquals("unknown", resources.get("processRssAvgBucket").asText());
            assertEquals("unknown", resources.get("processRssP95Bucket").asText());
        }

    }

    @Nested
    @DisplayName("使用情况")
    class UsageTests {

        @BeforeEach
        void stubContainer() {
            stubCollaborators();
            when(containerEnvDetector.isInContainer()).thenReturn(false);
            when(containerEnvDetector.getRuntime()).thenReturn(null);
        }

        @Test
        @DisplayName("无任何数据时各档位为 0，功能开关为 false")
        void buildSnapshot_emptyUsage() {
            JsonNode usage = service.buildSnapshot("s").get("usage");

            assertEquals("0", usage.get("storageCountBucket").asText());
            assertEquals("0", usage.get("downloadCountBucket24h").asText());
            assertEquals(0, usage.get("storageTypes").size());
            assertFalse(usage.at("/features/searchEnabled").asBoolean());
            assertFalse(usage.at("/features/shareUsed").asBoolean());
            assertFalse(usage.at("/features/shortLinkUsed").asBoolean());
        }

        @Test
        @DisplayName("存储源按类型聚合，仅统计启用与搜索开关为 true 的存储源，不含名称")
        void buildSnapshot_storageAggregation() {
            when(storageSourceMapper.selectList(any())).thenReturn(List.of(
                    source(StorageTypeEnum.LOCAL, true, true),
                    source(StorageTypeEnum.LOCAL, false, null),
                    source(StorageTypeEnum.ALIYUN, null, false),
                    source(null, true, false)));

            ObjectNode snapshot = service.buildSnapshot("s");
            JsonNode usage = snapshot.get("usage");

            assertEquals("2-5", usage.get("storageCountBucket").asText());
            assertEquals("2-5", usage.get("enabledStorageCountBucket").asText());
            assertEquals(2, usage.at("/storageTypes").size());
            assertEquals(2, usage.at("/storageTypes/" + StorageTypeEnum.LOCAL.getKey()).asInt());
            assertEquals(1, usage.at("/storageTypes/" + StorageTypeEnum.ALIYUN.getKey()).asInt());
            assertTrue(usage.at("/features/searchEnabled").asBoolean());
            assertFalse(snapshot.toString().contains("private-name"));
        }

        @Test
        @DisplayName("用户、分享、短链和下载数量按各自档位上报，缺失计数按 0 处理")
        void buildSnapshot_countsAndFeatureFlags() {
            when(userMapper.selectCount(isNull())).thenReturn(7L);
            when(shareLinkMapper.selectCount(isNull())).thenReturn(1L);
            when(shortLinkMapper.selectCount(isNull())).thenReturn(null);
            when(downloadLogMapper.selectCount(any())).thenReturn(150L);

            JsonNode usage = service.buildSnapshot("s").get("usage");

            assertEquals("6-20", usage.get("userCountBucket").asText());
            assertEquals("1", usage.get("shareCountBucket").asText());
            assertEquals("0", usage.get("shortLinkCountBucket").asText());
            assertEquals("100-999", usage.get("downloadCountBucket24h").asText());
            assertTrue(usage.at("/features/shareUsed").asBoolean());
            assertFalse(usage.at("/features/shortLinkUsed").asBoolean());
        }

    }

}