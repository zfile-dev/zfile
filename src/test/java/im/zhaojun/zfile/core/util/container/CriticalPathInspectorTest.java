package im.zhaojun.zfile.core.util.container;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.core.env.Environment;

import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 关键路径检查器测试.
 *
 * <p>覆盖容器 / 非容器、SQLite / MySQL、目录与单文件 bind、ro 等关键判定路径。
 *
 * @author zhaojun
 */
@DisplayName("CriticalPathInspector 关键路径检查器测试")
class CriticalPathInspectorTest {

    private ContainerEnvDetector detector;

    private Environment environment;

    private StaticListableBeanFactory contributors;

    private CriticalPathInspector inspector;

    @BeforeEach
    void setUp() {
        detector = mock(ContainerEnvDetector.class);
        environment = mock(Environment.class);
        contributors = new StaticListableBeanFactory();
        inspector = new CriticalPathInspector(detector, environment,
                contributors.getBeanProvider(CriticalPathContributor.class));

        // 默认所有可选配置返回空字符串，避免 NPE
        when(environment.getProperty(anyString(), anyString())).thenAnswer(inv -> inv.getArgument(1));
    }

    /**
     * 工具：在 mock environment 上覆盖单个配置项的默认返回.
     *
     * @param   key
     *          配置 key
     * @param   value
     *          覆盖返回值
     */
    private void stubProperty(String key, String value) {
        when(environment.getProperty(key, "")).thenReturn(value);
    }

    @Nested
    @DisplayName("非容器环境")
    class NonContainerTest {

        @Test
        @DisplayName("所有关键路径应标记为 NOT_APPLICABLE")
        void inspect_allNotApplicable() {
            when(detector.isInContainer()).thenReturn(false);
            when(detector.getBindMounts()).thenReturn(Collections.emptyList());
            stubProperty("spring.datasource.url", "jdbc:sqlite:/root/.zfile-v4/db/zfile");
            stubProperty("zfile.log.path", "/root/.zfile-v4/logs");
            stubProperty("spring.config.location", "/root/application.properties");

            List<CriticalPath> result = inspector.inspect();

            assertThat(result).hasSize(3);
            assertThat(result).extracting(CriticalPath::getStatus)
                    .containsExactly(MountStatus.NOT_APPLICABLE,
                            MountStatus.NOT_APPLICABLE,
                            MountStatus.NOT_APPLICABLE);
        }

    }

    @Nested
    @DisplayName("容器环境关键路径判定")
    class ContainerInspectionTest {

        @Test
        @DisplayName("SQLite + DB 目录已映射 → MOUNTED + HIGH")
        void inspect_sqliteMounted() {
            when(detector.isInContainer()).thenReturn(true);
            when(detector.getBindMounts()).thenReturn(List.of(
                    new MountPoint("/root/.zfile-v4/db", "ext4", false,
                            "/host/zfile/db", VolumeType.BIND)
            ));
            stubProperty("spring.datasource.url", "jdbc:sqlite:/root/.zfile-v4/db/zfile");

            CriticalPath db = findByKey(inspector.inspect(), "db");

            assertThat(db.getContainerPath()).isEqualTo("/root/.zfile-v4/db");
            assertThat(db.getStatus()).isEqualTo(MountStatus.MOUNTED);
            assertThat(db.getSeverity()).isEqualTo(PathSeverity.HIGH);
            assertThat(db.getSuggestion()).isNull();
        }

        @Test
        @DisplayName("SQLite + DB 目录未映射 → UNMOUNTED，建议含 -v")
        void inspect_sqliteUnmounted() {
            when(detector.isInContainer()).thenReturn(true);
            when(detector.getBindMounts()).thenReturn(Collections.emptyList());
            stubProperty("spring.datasource.url", "jdbc:sqlite:/root/.zfile-v4/db/zfile");

            CriticalPath db = findByKey(inspector.inspect(), "db");

            assertThat(db.getStatus()).isEqualTo(MountStatus.UNMOUNTED);
            assertThat(db.getSeverity()).isEqualTo(PathSeverity.HIGH);
            assertThat(db.getSuggestion()).contains("-v").contains("/root/.zfile-v4/db");
        }

        @Test
        @DisplayName("MySQL URL → EXTERNAL_DB + INFO，不参与异常判定")
        void inspect_mysqlExternal() {
            when(detector.isInContainer()).thenReturn(true);
            when(detector.getBindMounts()).thenReturn(Collections.emptyList());
            stubProperty("spring.datasource.url",
                    "jdbc:mysql://127.0.0.1:3306/zfile?characterEncoding=utf8");

            CriticalPath db = findByKey(inspector.inspect(), "db");

            assertThat(db.getStatus()).isEqualTo(MountStatus.EXTERNAL_DB);
            assertThat(db.getSeverity()).isEqualTo(PathSeverity.INFO);
            assertThat(db.getContainerPath()).isNull();
        }

        @Test
        @DisplayName("MySQL URL + zfile.db.path → EXTERNAL_DB 仍 INFO，但解析出 db 目录便于装配器附着匿名卷行")
        void inspect_mysqlExternalResolvesDbDir() {
            when(detector.isInContainer()).thenReturn(true);
            when(detector.getBindMounts()).thenReturn(Collections.emptyList());
            stubProperty("spring.datasource.url",
                    "jdbc:mysql://127.0.0.1:3306/zfile?characterEncoding=utf8");
            stubProperty("zfile.db.path", "/root/.zfile-v4/db/zfile");

            CriticalPath db = findByKey(inspector.inspect(), "db");

            assertThat(db.getStatus()).isEqualTo(MountStatus.EXTERNAL_DB);
            assertThat(db.getSeverity()).isEqualTo(PathSeverity.INFO);
            assertThat(db.getContainerPath()).isEqualTo("/root/.zfile-v4/db");
        }

        @Test
        @DisplayName("日志目录未映射 → UNMOUNTED + MEDIUM")
        void inspect_logUnmounted() {
            when(detector.isInContainer()).thenReturn(true);
            when(detector.getBindMounts()).thenReturn(Collections.emptyList());
            stubProperty("zfile.log.path", "/root/.zfile-v4/logs");

            CriticalPath log = findByKey(inspector.inspect(), "log");

            assertThat(log.getStatus()).isEqualTo(MountStatus.UNMOUNTED);
            assertThat(log.getSeverity()).isEqualTo(PathSeverity.MEDIUM);
            assertThat(log.getContainerPath()).isEqualTo("/root/.zfile-v4/logs");
            assertThat(log.getSuggestion()).contains("-v").contains("/root/.zfile-v4/logs");
        }

        @Test
        @DisplayName("日志目录已映射 → MOUNTED + MEDIUM")
        void inspect_logMounted() {
            when(detector.isInContainer()).thenReturn(true);
            when(detector.getBindMounts()).thenReturn(List.of(
                    new MountPoint("/root/.zfile-v4/logs", "ext4", false,
                            "/host/zfile/logs", VolumeType.BIND)
            ));
            stubProperty("zfile.log.path", "/root/.zfile-v4/logs");

            CriticalPath log = findByKey(inspector.inspect(), "log");

            assertThat(log.getStatus()).isEqualTo(MountStatus.MOUNTED);
            assertThat(log.getSeverity()).isEqualTo(PathSeverity.MEDIUM);
        }

        @Test
        @DisplayName("配置文件全 classpath → NOT_APPLICABLE")
        void inspect_configClasspathOnly() {
            when(detector.isInContainer()).thenReturn(true);
            when(detector.getBindMounts()).thenReturn(Collections.emptyList());
            stubProperty("spring.config.import", "classpath:application-default.properties");

            CriticalPath config = findByKey(inspector.inspect(), "config");

            assertThat(config.getStatus()).isEqualTo(MountStatus.NOT_APPLICABLE);
            assertThat(config.getSeverity()).isEqualTo(PathSeverity.INFO);
        }

        @Test
        @DisplayName("单文件 bind 的 application.properties → MOUNTED")
        void inspect_singleFileConfigMounted() {
            when(detector.isInContainer()).thenReturn(true);
            when(detector.getBindMounts()).thenReturn(List.of(
                    new MountPoint("/root/application.properties", "ext4", false,
                            "/host/zfile/application.properties", VolumeType.BIND)
            ));
            stubProperty("spring.config.location", "/root/application.properties");

            CriticalPath config = findByKey(inspector.inspect(), "config");

            assertThat(config.getStatus()).isEqualTo(MountStatus.MOUNTED);
            assertThat(config.getContainerPath()).isEqualTo("/root/application.properties");
            assertThat(config.getSeverity()).isEqualTo(PathSeverity.MEDIUM);
        }

        @Test
        @DisplayName("单文件 bind 路径不在挂载列表 → UNMOUNTED，目录前缀不应误判")
        void inspect_singleFileUnmountedNoPrefixMatch() {
            when(detector.isInContainer()).thenReturn(true);
            // 注意：/root 是目录挂载，不能让 /root/application.properties 单文件按前缀“蹭”到 MOUNTED
            when(detector.getBindMounts()).thenReturn(List.of(
                    new MountPoint("/root", "ext4", false, "/host/root", VolumeType.BIND)
            ));
            stubProperty("spring.config.location", "/root/application.properties");

            CriticalPath config = findByKey(inspector.inspect(), "config");

            assertThat(config.getStatus()).isEqualTo(MountStatus.UNMOUNTED);
        }

        @Test
        @DisplayName("DB 挂载但只读 → READ_ONLY")
        void inspect_dbReadOnly() {
            when(detector.isInContainer()).thenReturn(true);
            when(detector.getBindMounts()).thenReturn(List.of(
                    new MountPoint("/root/.zfile-v4/db", "ext4", true,
                            "/host/zfile/db", VolumeType.BIND)
            ));
            stubProperty("spring.datasource.url", "jdbc:sqlite:/root/.zfile-v4/db/zfile");

            CriticalPath db = findByKey(inspector.inspect(), "db");

            assertThat(db.getStatus()).isEqualTo(MountStatus.READ_ONLY);
            assertThat(db.getSeverity()).isEqualTo(PathSeverity.HIGH);
        }

        @Test
        @DisplayName("DB 目录是挂载点的子路径 → MOUNTED（深路径匹配）")
        void inspect_dbDirIsSubPathOfMount() {
            when(detector.isInContainer()).thenReturn(true);
            // 实际挂载 /root/.zfile-v4，DB 目录是 /root/.zfile-v4/db
            when(detector.getBindMounts()).thenReturn(List.of(
                    new MountPoint("/root/.zfile-v4", "ext4", false,
                            "/host/zfile", VolumeType.BIND)
            ));
            stubProperty("spring.datasource.url", "jdbc:sqlite:/root/.zfile-v4/db/zfile");

            CriticalPath db = findByKey(inspector.inspect(), "db");

            assertThat(db.getStatus()).isEqualTo(MountStatus.MOUNTED);
        }

    }

    @Nested
    @DisplayName("匿名卷 / 命名卷判定")
    class VolumeTypeInspectionTest {

        @Test
        @DisplayName("DB 命中匿名卷 → ANON_VOLUME，建议含 -v")
        void inspect_dbAnonVolume() {
            when(detector.isInContainer()).thenReturn(true);
            when(detector.getBindMounts()).thenReturn(List.of(
                    new MountPoint("/root/.zfile-v4/db", "ext4", false,
                            "/var/lib/docker/volumes/"
                                    + "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
                                    + "/_data",
                            VolumeType.ANON_VOLUME)
            ));
            stubProperty("spring.datasource.url", "jdbc:sqlite:/root/.zfile-v4/db/zfile");

            CriticalPath db = findByKey(inspector.inspect(), "db");

            assertThat(db.getStatus()).isEqualTo(MountStatus.ANON_VOLUME);
            assertThat(db.getSeverity()).isEqualTo(PathSeverity.HIGH);
            assertThat(db.getSuggestion()).contains("-v").contains("/root/.zfile-v4/db");
        }

        @Test
        @DisplayName("DB 命中命名卷 → MOUNTED（用户有意持久化）")
        void inspect_dbNamedVolume() {
            when(detector.isInContainer()).thenReturn(true);
            when(detector.getBindMounts()).thenReturn(List.of(
                    new MountPoint("/root/.zfile-v4/db", "ext4", false,
                            "/var/lib/docker/volumes/zfile-db/_data", VolumeType.NAMED_VOLUME)
            ));
            stubProperty("spring.datasource.url", "jdbc:sqlite:/root/.zfile-v4/db/zfile");

            CriticalPath db = findByKey(inspector.inspect(), "db");

            assertThat(db.getStatus()).isEqualTo(MountStatus.MOUNTED);
            assertThat(db.getSeverity()).isEqualTo(PathSeverity.HIGH);
            assertThat(db.getSuggestion()).isNull();
        }

        @Test
        @DisplayName("DB 命中真实 bind → MOUNTED")
        void inspect_dbRealBind() {
            when(detector.isInContainer()).thenReturn(true);
            when(detector.getBindMounts()).thenReturn(List.of(
                    new MountPoint("/root/.zfile-v4/db", "ext4", false,
                            "/host/zfile/db", VolumeType.BIND)
            ));
            stubProperty("spring.datasource.url", "jdbc:sqlite:/root/.zfile-v4/db/zfile");

            CriticalPath db = findByKey(inspector.inspect(), "db");

            assertThat(db.getStatus()).isEqualTo(MountStatus.MOUNTED);
            assertThat(db.getSuggestion()).isNull();
        }

        @Test
        @DisplayName("匿名卷 + 只读 → 仍 ANON_VOLUME（匿名优先于只读）")
        void inspect_dbAnonVolumeReadOnlyTakesPriority() {
            when(detector.isInContainer()).thenReturn(true);
            when(detector.getBindMounts()).thenReturn(List.of(
                    new MountPoint("/root/.zfile-v4/db", "ext4", true,
                            "/var/lib/docker/volumes/"
                                    + "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
                                    + "/_data",
                            VolumeType.ANON_VOLUME)
            ));
            stubProperty("spring.datasource.url", "jdbc:sqlite:/root/.zfile-v4/db/zfile");

            CriticalPath db = findByKey(inspector.inspect(), "db");

            assertThat(db.getStatus()).isEqualTo(MountStatus.ANON_VOLUME);
        }

        @Test
        @DisplayName("日志目录命中匿名卷 → ANON_VOLUME（log/config 一致语义）")
        void inspect_logAnonVolume() {
            when(detector.isInContainer()).thenReturn(true);
            when(detector.getBindMounts()).thenReturn(List.of(
                    new MountPoint("/root/.zfile-v4/logs", "ext4", false,
                            "/var/lib/docker/volumes/"
                                    + "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210"
                                    + "/_data",
                            VolumeType.ANON_VOLUME)
            ));
            stubProperty("zfile.log.path", "/root/.zfile-v4/logs");

            CriticalPath log = findByKey(inspector.inspect(), "log");

            assertThat(log.getStatus()).isEqualTo(MountStatus.ANON_VOLUME);
            assertThat(log.getSeverity()).isEqualTo(PathSeverity.MEDIUM);
            assertThat(log.getSuggestion()).contains("-v").contains("/root/.zfile-v4/logs");
        }

    }

    @Nested
    @DisplayName("配置文件路径解析与下载建议")
    class ConfigFilePathTest {

        @Test
        @DisplayName("resolveConfigFilePath 返回 spring.config.location 解析出的外置绝对路径")
        void resolveConfigFilePath_returnsExternalLocation() {
            stubProperty("spring.config.location", "/root/application.properties");

            assertThat(inspector.resolveConfigFilePath()).isEqualTo("/root/application.properties");
        }

        @Test
        @DisplayName("全部 classpath / 未配置外置文件 → resolveConfigFilePath 返回 null")
        void resolveConfigFilePath_allClasspathReturnsNull() {
            // 默认 setUp 已让所有配置项返回空字符串，等价于未配置外置文件
            assertThat(inspector.resolveConfigFilePath()).isNull();
        }

        @Test
        @DisplayName("config 未挂载 → 建议给出具体宿主示例路径(/opt/zfile/...)，不再出现 /your/host/file 占位")
        void inspect_configUnmountedSuggestionUsesConcreteHostPath() {
            when(detector.isInContainer()).thenReturn(true);
            when(detector.getBindMounts()).thenReturn(Collections.emptyList());
            stubProperty("spring.config.location", "/root/application.properties");

            CriticalPath config = findByKey(inspector.inspect(), "config");

            assertThat(config.getStatus()).isEqualTo(MountStatus.UNMOUNTED);
            assertThat(config.getSuggestion())
                    .contains("-v")
                    .contains("/opt/zfile/application.properties:/root/application.properties")
                    .doesNotContain("/your/host/file");
        }

    }

    @Nested
    @DisplayName("业务模块追加的目录")
    class ContributedDirectoryTest {

        @Test
        @DisplayName("追加的目录排在内置路径之后并按目录判定挂载，未提供目录的模块不追加")
        void inspect_contributedDirectoryAppended() {
            when(detector.isInContainer()).thenReturn(true);
            when(detector.getBindMounts()).thenReturn(List.of(
                    new MountPoint("/root/.zfile-v4/cache", "ext4", false, "/host/zfile/cache", VolumeType.BIND)));
            contributors.addBean("thumbnail", (CriticalPathContributor) () -> new CriticalPathCandidate(
                    "thumbnail", "缩略图缓存目录", "/root/.zfile-v4/cache/thumbnail", PathSeverity.MEDIUM));
            contributors.addBean("inactive", (CriticalPathContributor) () -> null);

            List<CriticalPath> result = inspector.inspect();

            assertThat(result).extracting(CriticalPath::getKey).containsExactly("db", "log", "config", "thumbnail");
            assertThat(result.get(3).getStatus()).isEqualTo(MountStatus.MOUNTED);
            assertThat(result.get(3).getSeverity()).isEqualTo(PathSeverity.MEDIUM);
        }

        @Test
        @DisplayName("单独检查未映射的目录 → UNMOUNTED，建议映射该目录")
        void inspectDirectory_unmounted() {
            when(detector.isInContainer()).thenReturn(true);
            when(detector.getBindMounts()).thenReturn(Collections.emptyList());

            CriticalPath result = inspector.inspectDirectory(new CriticalPathCandidate(
                    "thumbnail", "缩略图缓存目录", "/root/.zfile-v4/cache/thumbnail", PathSeverity.MEDIUM));

            assertThat(result.getStatus()).isEqualTo(MountStatus.UNMOUNTED);
            assertThat(result.getSuggestion()).contains("-v").contains(":/root/.zfile-v4/cache/thumbnail");
        }

    }

    /**
     * 工具：按 key 查找关键路径条目.
     *
     * @param   list
     *          检查结果列表
     * @param   key
     *          目标 key
     * @return  匹配的 CriticalPath
     */
    private CriticalPath findByKey(List<CriticalPath> list, String key) {
        return list.stream()
                .filter(cp -> key.equals(cp.getKey()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("未找到 key=" + key));
    }

}