package im.zhaojun.zfile.core.util.container;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 统一挂载表装配器测试.
 *
 * <p>覆盖真实行去重、关键路径命中真实行打标签（含多祖先挂载取最长匹配）、
 * 未命中 / 不可附着状态生成虚拟行、多标签与 suggestion 合并去重、最终行排序、
 * 空白 path 挂载边界等关键装配路径。纯单元测试，不加载 Spring 上下文。
 *
 * @author zhaojun
 */
@DisplayName("MountTableAssembler 统一挂载表装配器测试")
class MountTableAssemblerTest {

    private final MountTableAssembler assembler = new MountTableAssembler();

    /**
     * 工具：构造数据库目录关键路径检查结果.
     *
     * @param   containerPath
     *          容器内路径
     * @param   status
     *          挂载状态
     * @param   suggestion
     *          修复建议
     * @return  数据库目录 CriticalPath
     */
    private CriticalPath dbPath(String containerPath, MountStatus status, String suggestion) {
        return new CriticalPath("db", "数据库目录", containerPath, status,
                PathSeverity.HIGH, suggestion);
    }

    /**
     * 工具：构造日志目录关键路径检查结果.
     *
     * @param   containerPath
     *          容器内路径
     * @param   status
     *          挂载状态
     * @return  日志目录 CriticalPath
     */
    private CriticalPath logPath(String containerPath, MountStatus status) {
        return new CriticalPath("log", "日志目录", containerPath, status,
                PathSeverity.MEDIUM, null);
    }

    /**
     * 工具：构造配置文件关键路径检查结果.
     *
     * @param   containerPath
     *          容器内路径
     * @param   status
     *          挂载状态
     * @return  配置文件 CriticalPath
     */
    private CriticalPath configPath(String containerPath, MountStatus status) {
        return new CriticalPath("config", "配置文件", containerPath, status,
                PathSeverity.MEDIUM, null);
    }

    /**
     * 工具：按容器路径与虚拟标记查找行.
     *
     * @param   rows
     *          统一挂载表行列表
     * @param   containerPath
     *          目标容器路径
     * @param   virtual
     *          是否虚拟行
     * @return  匹配的行
     */
    private UnifiedMountRow findRow(List<UnifiedMountRow> rows, String containerPath, boolean virtual) {
        return rows.stream()
                .filter(r -> virtual == r.isVirtual())
                .filter(r -> containerPath == null
                        ? r.getContainerPath() == null
                        : containerPath.equals(r.getContainerPath()))
                .findFirst()
                .orElseThrow(() -> new AssertionError(
                        "未找到行 containerPath=" + containerPath + ", virtual=" + virtual));
    }

    /**
     * 工具：按关键路径 key 查找某行上的标签.
     *
     * @param   row
     *          统一挂载表行
     * @param   key
     *          关键路径 key
     * @return  匹配的标签
     */
    private CriticalTag tagOf(UnifiedMountRow row, String key) {
        return row.getCriticalTags().stream()
                .filter(t -> key.equals(t.getKey()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("未找到标签 key=" + key));
    }

    @Nested
    @DisplayName("真实行去重与关键路径命中")
    class RealRowTest {

        @Test
        @DisplayName("① 相同 db 挂载重复 + db MOUNTED → 仅 1 行且字段精确等于挂载")
        void assemble_duplicateMountDeduped() {
            MountPoint mp1 = new MountPoint("/root/.zfile-v4/db", "ext4", false,
                    "/host/zfile/db", VolumeType.BIND);
            MountPoint mp2 = new MountPoint("/root/.zfile-v4/db", "xfs", true,
                    "/host/other/db", VolumeType.NAMED_VOLUME);

            List<UnifiedMountRow> rows = assembler.assemble(
                    List.of(mp1, mp2),
                    List.of(dbPath("/root/.zfile-v4/db", MountStatus.MOUNTED, null)));

            assertThat(rows).hasSize(1);
            UnifiedMountRow row = rows.get(0);
            assertThat(row.isVirtual()).isFalse();
            // 重复路径取首条挂载，字段精确等于 mp1
            assertThat(row.getContainerPath()).isEqualTo("/root/.zfile-v4/db");
            assertThat(row.getHostPath()).isEqualTo("/host/zfile/db");
            assertThat(row.getFsType()).isEqualTo("ext4");
            assertThat(row.getVolumeType()).isEqualTo("BIND");
            assertThat(row.getReadOnly()).isEqualTo(Boolean.FALSE);
            assertThat(row.getCriticalTags()).extracting(CriticalTag::getKey)
                    .containsExactly("db");
        }

        @Test
        @DisplayName("② mount /root/.zfile-v4 + db 子目录 → db 标签挂到 /root/.zfile-v4 行")
        void assemble_dbTagOnParentMount() {
            MountPoint mp = new MountPoint("/root/.zfile-v4", "ext4", false,
                    "/host/zfile", VolumeType.BIND);

            List<UnifiedMountRow> rows = assembler.assemble(
                    List.of(mp),
                    List.of(dbPath("/root/.zfile-v4/db", MountStatus.MOUNTED, null)));

            assertThat(rows).hasSize(1);
            UnifiedMountRow row = findRow(rows, "/root/.zfile-v4", false);
            assertThat(row.getCriticalTags()).extracting(CriticalTag::getKey)
                    .containsExactly("db");
            assertThat(tagOf(row, "db").getContainerPath()).isEqualTo("/root/.zfile-v4/db");
        }

        @Test
        @DisplayName("③ mount /root/.zfile-v4 + db、log 各在子目录 → 1 行含 [db,log] 两标签")
        void assemble_dbAndLogTagsOnSameMount() {
            MountPoint mp = new MountPoint("/root/.zfile-v4", "ext4", false,
                    "/host/zfile", VolumeType.BIND);

            List<UnifiedMountRow> rows = assembler.assemble(
                    List.of(mp),
                    List.of(dbPath("/root/.zfile-v4/db", MountStatus.MOUNTED, null),
                            logPath("/root/.zfile-v4/logs", MountStatus.MOUNTED)));

            assertThat(rows).hasSize(1);
            UnifiedMountRow row = rows.get(0);
            assertThat(row.isVirtual()).isFalse();
            assertThat(row.getCriticalTags()).extracting(CriticalTag::getKey)
                    .containsExactly("db", "log");
        }

        @Test
        @DisplayName("⑨ mount 不被任何关键路径匹配 → 普通行 criticalTags 空、virtual=false")
        void assemble_unmatchedMountKeepsPlainRow() {
            MountPoint mp = new MountPoint("/data/files", "ext4", false,
                    "/host/files", VolumeType.BIND);

            List<UnifiedMountRow> rows = assembler.assemble(
                    List.of(mp),
                    List.of(dbPath("/root/.zfile-v4/db", MountStatus.UNMOUNTED, "建议 -v")));

            UnifiedMountRow row = findRow(rows, "/data/files", false);
            assertThat(row.getCriticalTags()).isEmpty();
            assertThat(row.isVirtual()).isFalse();
        }

        @Test
        @DisplayName("⑩ mount readOnly=true → 行 readOnly 为 Boolean.TRUE（非 null）")
        void assemble_readOnlyMountKeepsTrue() {
            MountPoint mp = new MountPoint("/mnt/storage", "ext4", true,
                    "/host/storage", VolumeType.BIND);

            List<UnifiedMountRow> rows = assembler.assemble(
                    List.of(mp), List.of());

            UnifiedMountRow row = findRow(rows, "/mnt/storage", false);
            assertThat(row.getReadOnly()).isEqualTo(Boolean.TRUE);
            assertThat(row.getReadOnly()).isNotNull();
        }

    }

    @Nested
    @DisplayName("虚拟行生成")
    class VirtualRowTest {

        @Test
        @DisplayName("④ mount /root + config 文件 → /root 行无 config 标签，另有 config 虚拟行")
        void assemble_configFileNotPrefixMatched() {
            MountPoint mp = new MountPoint("/root", "ext4", false,
                    "/host/root", VolumeType.BIND);

            List<UnifiedMountRow> rows = assembler.assemble(
                    List.of(mp),
                    List.of(configPath("/root/application.properties", MountStatus.MOUNTED)));

            UnifiedMountRow realRow = findRow(rows, "/root", false);
            assertThat(realRow.getCriticalTags()).isEmpty();

            UnifiedMountRow virtualRow = findRow(rows, "/root/application.properties", true);
            assertThat(virtualRow.isVirtual()).isTrue();
            assertThat(virtualRow.getCriticalTags()).extracting(CriticalTag::getKey)
                    .containsExactly("config");
        }

        @Test
        @DisplayName("⑤ mount /data/db2 + db /data/db → db 不挂 /data/db2，生成 db 虚拟行")
        void assemble_siblingDirNotMatched() {
            MountPoint mp = new MountPoint("/data/db2", "ext4", false,
                    "/host/db2", VolumeType.BIND);

            List<UnifiedMountRow> rows = assembler.assemble(
                    List.of(mp),
                    List.of(dbPath("/data/db", MountStatus.MOUNTED, null)));

            UnifiedMountRow realRow = findRow(rows, "/data/db2", false);
            assertThat(realRow.getCriticalTags()).isEmpty();

            UnifiedMountRow virtualRow = findRow(rows, "/data/db", true);
            assertThat(virtualRow.isVirtual()).isTrue();
            assertThat(virtualRow.getCriticalTags()).extracting(CriticalTag::getKey)
                    .containsExactly("db");
        }

        @Test
        @DisplayName("⑥ 无 mount + db UNMOUNTED → db 虚拟行 readOnly=null、suggestion 原样")
        void assemble_unmountedDbVirtualRow() {
            List<UnifiedMountRow> rows = assembler.assemble(
                    List.of(),
                    List.of(dbPath("/root/.zfile-v4/db", MountStatus.UNMOUNTED,
                            "建议在 docker run 中添加 -v /your/host/path:/root/.zfile-v4/db")));

            UnifiedMountRow row = findRow(rows, "/root/.zfile-v4/db", true);
            assertThat(row.isVirtual()).isTrue();
            assertThat(row.getReadOnly()).isNull();
            assertThat(row.getHostPath()).isNull();
            assertThat(row.getVolumeType()).isNull();
            assertThat(row.getFsType()).isNull();
            assertThat(row.getSuggestion())
                    .isEqualTo("建议在 docker run 中添加 -v /your/host/path:/root/.zfile-v4/db");
            assertThat(tagOf(row, "db").getStatus()).isEqualTo("UNMOUNTED");
        }

        @Test
        @DisplayName("⑦ db EXTERNAL_DB containerPath=null → 虚拟行 containerPath=null、标签状态 EXTERNAL_DB")
        void assemble_externalDbVirtualRow() {
            List<UnifiedMountRow> rows = assembler.assemble(
                    List.of(),
                    List.of(dbPath(null, MountStatus.EXTERNAL_DB,
                            "当前使用外部数据库，无需关心容器内数据库文件映射")));

            UnifiedMountRow row = findRow(rows, null, true);
            assertThat(row.isVirtual()).isTrue();
            assertThat(row.getContainerPath()).isNull();
            assertThat(tagOf(row, "db").getStatus()).isEqualTo("EXTERNAL_DB");
        }

        @Test
        @DisplayName("⑦b db EXTERNAL_DB + db 目录命中匿名卷真实行 → 合并为单条真实行，不再单独虚拟行")
        void assemble_externalDbAttachesToAnonVolumeRow() {
            MountPoint anonDb = new MountPoint("/root/.zfile-v4/db", "ext4", false,
                    "/var/lib/docker/volumes/anon-db/_data", VolumeType.ANON_VOLUME);

            List<UnifiedMountRow> rows = assembler.assemble(
                    List.of(anonDb),
                    List.of(dbPath("/root/.zfile-v4/db", MountStatus.EXTERNAL_DB,
                            "当前使用外部数据库，无需关心容器内数据库文件映射")));

            // 外部库 db 目录命中匿名卷真实行 → 附着 db 标签合并，全表仅此一条 db 相关行
            assertThat(rows).hasSize(1);
            UnifiedMountRow row = findRow(rows, "/root/.zfile-v4/db", false);
            assertThat(row.isVirtual()).isFalse();
            assertThat(row.getVolumeType()).isEqualTo("ANON_VOLUME");
            assertThat(tagOf(row, "db").getStatus()).isEqualTo("EXTERNAL_DB");
            assertThat(rows).noneMatch(UnifiedMountRow::isVirtual);
        }

        @Test
        @DisplayName("⑦c db EXTERNAL_DB + db 目录无真实挂载 → 退化为虚拟行（containerPath 透传）")
        void assemble_externalDbNoMountStaysVirtual() {
            List<UnifiedMountRow> rows = assembler.assemble(
                    List.of(),
                    List.of(dbPath("/root/.zfile-v4/db", MountStatus.EXTERNAL_DB,
                            "当前使用外部数据库，无需关心容器内数据库文件映射")));

            UnifiedMountRow row = findRow(rows, "/root/.zfile-v4/db", true);
            assertThat(row.isVirtual()).isTrue();
            assertThat(tagOf(row, "db").getStatus()).isEqualTo("EXTERNAL_DB");
        }

    }

    @Nested
    @DisplayName("匿名卷与单标签精确字段")
    class AnonVolumeTest {

        @Test
        @DisplayName("⑧ mount ANON_VOLUME + db ANON_VOLUME → 真实行字段精确、标签状态 ANON_VOLUME")
        void assemble_anonVolumeRealRowWithTag() {
            MountPoint mp = new MountPoint("/root/.zfile-v4/db", "ext4", false,
                    "/var/lib/docker/volumes/"
                            + "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
                            + "/_data",
                    VolumeType.ANON_VOLUME);

            List<UnifiedMountRow> rows = assembler.assemble(
                    List.of(mp),
                    List.of(dbPath("/root/.zfile-v4/db", MountStatus.ANON_VOLUME,
                            "建议在 docker run 中添加 -v /your/host/path:/root/.zfile-v4/db")));

            assertThat(rows).hasSize(1);
            UnifiedMountRow row = rows.get(0);
            assertThat(row.isVirtual()).isFalse();
            assertThat(row.getVolumeType()).isEqualTo("ANON_VOLUME");
            CriticalTag tag = tagOf(row, "db");
            assertThat(tag.getStatus()).isEqualTo("ANON_VOLUME");
            // ANON_VOLUME 可附着至真实行，suggestion 由 CriticalPath 原样透传（无合并）
            assertThat(row.getSuggestion())
                    .isEqualTo("建议在 docker run 中添加 -v /your/host/path:/root/.zfile-v4/db");
        }

    }

    @Nested
    @DisplayName("排序、suggestion 合并去重与空白挂载边界")
    class SortMergeAndBlankTest {

        @Test
        @DisplayName("⑪ db/log/config 命中 + 普通挂载 → 标签行在前(db→log→config)，普通行按容器路径长度倒序")
        void assemble_mixedRowOrdering() {
            // 三条精确挂载分别命中 db / log / config（均 MOUNTED，可附着真实行）
            MountPoint dbMount = new MountPoint("/root/.zfile-v4/db", "ext4", false,
                    "/host/db", VolumeType.BIND);
            MountPoint logMount = new MountPoint("/root/.zfile-v4/logs", "ext4", false,
                    "/host/logs", VolumeType.BIND);
            MountPoint configMount = new MountPoint("/root/app.properties", "ext4", false,
                    "/host/app.properties", VolumeType.BIND);
            // 两条普通挂载，容器路径长度不同（22 与 6），不被任何关键路径命中
            MountPoint plainLong = new MountPoint("/data/longer/path/here", "ext4", false,
                    "/host/plain-long", VolumeType.BIND);
            MountPoint plainShort = new MountPoint("/mnt/x", "ext4", false,
                    "/host/plain-short", VolumeType.BIND);

            // 故意打乱输入顺序，验证最终顺序由排序规则决定而非输入顺序
            List<UnifiedMountRow> rows = assembler.assemble(
                    List.of(plainShort, configMount, logMount, plainLong, dbMount),
                    List.of(dbPath("/root/.zfile-v4/db", MountStatus.MOUNTED, null),
                            logPath("/root/.zfile-v4/logs", MountStatus.MOUNTED),
                            configPath("/root/app.properties", MountStatus.MOUNTED)));

            // 逐行 containerPath 精确顺序：带标签行 db→log→config 在前，普通行按长度倒序
            assertThat(rows).extracting(UnifiedMountRow::getContainerPath)
                    .containsExactly(
                            "/root/.zfile-v4/db",
                            "/root/.zfile-v4/logs",
                            "/root/app.properties",
                            "/data/longer/path/here",
                            "/mnt/x");
            assertThat(findRow(rows, "/root/.zfile-v4/db", false).getCriticalTags())
                    .extracting(CriticalTag::getKey).containsExactly("db");
            assertThat(findRow(rows, "/root/.zfile-v4/logs", false).getCriticalTags())
                    .extracting(CriticalTag::getKey).containsExactly("log");
            assertThat(findRow(rows, "/root/app.properties", false).getCriticalTags())
                    .extracting(CriticalTag::getKey).containsExactly("config");
            assertThat(findRow(rows, "/data/longer/path/here", false).getCriticalTags()).isEmpty();
            assertThat(findRow(rows, "/mnt/x", false).getCriticalTags()).isEmpty();
        }

        @Test
        @DisplayName("⑫a 同一真实行被 db、log 命中且建议不同 → suggestion 按换行合并")
        void assemble_suggestionMergedWhenDifferent() {
            // 父挂载同时被 db 子目录与 log 子目录命中，挂到同一真实行
            MountPoint parent = new MountPoint("/root/.zfile-v4", "ext4", false,
                    "/host/zfile", VolumeType.BIND);

            List<UnifiedMountRow> rows = assembler.assemble(
                    List.of(parent),
                    List.of(dbPath("/root/.zfile-v4/db", MountStatus.MOUNTED, "建议 db -v"),
                            new CriticalPath("log", "日志目录", "/root/.zfile-v4/logs",
                                    MountStatus.MOUNTED, PathSeverity.MEDIUM, "建议 log -v")));

            assertThat(rows).hasSize(1);
            UnifiedMountRow row = rows.get(0);
            assertThat(row.getCriticalTags()).extracting(CriticalTag::getKey)
                    .containsExactly("db", "log");
            // db 建议先合入，log 建议不同则换行追加
            assertThat(row.getSuggestion()).isEqualTo("建议 db -v\n建议 log -v");
        }

        @Test
        @DisplayName("⑫b 同一真实行被 db、log 命中且建议相同 → suggestion 不重复追加")
        void assemble_suggestionNotDuplicatedWhenSame() {
            MountPoint parent = new MountPoint("/root/.zfile-v4", "ext4", false,
                    "/host/zfile", VolumeType.BIND);
            String same = "建议在 docker run 中添加 -v /your/host/path:/root/.zfile-v4";

            List<UnifiedMountRow> rows = assembler.assemble(
                    List.of(parent),
                    List.of(dbPath("/root/.zfile-v4/db", MountStatus.MOUNTED, same),
                            new CriticalPath("log", "日志目录", "/root/.zfile-v4/logs",
                                    MountStatus.MOUNTED, PathSeverity.MEDIUM, same)));

            assertThat(rows).hasSize(1);
            UnifiedMountRow row = rows.get(0);
            assertThat(row.getCriticalTags()).extracting(CriticalTag::getKey)
                    .containsExactly("db", "log");
            // 相同建议第二次命中不重复追加，结果仍为单行原值
            assertThat(row.getSuggestion()).isEqualTo(same);
        }

        @Test
        @DisplayName("⑬ db critical 选最长匹配真实行：/root/.zfile-v4 与 /root/.zfile-v4/db 共存 → 挂到 /root/.zfile-v4/db")
        void assemble_dbAttachesToLongestMatchingRow() {
            MountPoint parent = new MountPoint("/root/.zfile-v4", "ext4", false,
                    "/host/zfile", VolumeType.BIND);
            MountPoint dbDir = new MountPoint("/root/.zfile-v4/db", "ext4", false,
                    "/host/zfile-db", VolumeType.BIND);

            // 父挂载先于精确挂载输入，验证不依赖输入顺序，取最具体（最长）匹配
            List<UnifiedMountRow> rows = assembler.assemble(
                    List.of(parent, dbDir),
                    List.of(dbPath("/root/.zfile-v4/db", MountStatus.MOUNTED, null)));

            UnifiedMountRow dbRow = findRow(rows, "/root/.zfile-v4/db", false);
            assertThat(dbRow.getCriticalTags()).extracting(CriticalTag::getKey)
                    .containsExactly("db");
            // 父挂载行不得携带 db 标签
            UnifiedMountRow parentRow = findRow(rows, "/root/.zfile-v4", false);
            assertThat(parentRow.getCriticalTags()).isEmpty();
        }

        @Test
        @DisplayName("⑭ 空白 path 挂载 → 不产生真实行、不异常、不扩大目录匹配")
        void assemble_blankPathMountSkipped() {
            MountPoint blank = new MountPoint("   ", "ext4", false,
                    "/host/blank", VolumeType.BIND);
            MountPoint normal = new MountPoint("/data/files", "ext4", false,
                    "/host/files", VolumeType.BIND);

            List<UnifiedMountRow> rows = assembler.assemble(
                    List.of(blank, normal),
                    List.of(dbPath("/root/.zfile-v4/db", MountStatus.UNMOUNTED,
                            "建议在 docker run 中添加 -v /your/host/path:/root/.zfile-v4/db")));

            // 空白挂载不产生任何真实行（空白与原值均不出现）
            assertThat(rows).extracting(UnifiedMountRow::getContainerPath)
                    .doesNotContain("   ");
            assertThat(rows).filteredOn(r -> !r.isVirtual())
                    .extracting(UnifiedMountRow::getContainerPath)
                    .containsExactly("/data/files");
            // 空白挂载未被当作匹配，db 仍落为虚拟行如实告警
            UnifiedMountRow dbVirtual = findRow(rows, "/root/.zfile-v4/db", true);
            assertThat(dbVirtual.isVirtual()).isTrue();
            assertThat(dbVirtual.getCriticalTags()).extracting(CriticalTag::getKey)
                    .containsExactly("db");
            assertThat(tagOf(dbVirtual, "db").getStatus()).isEqualTo("UNMOUNTED");
        }

    }

}