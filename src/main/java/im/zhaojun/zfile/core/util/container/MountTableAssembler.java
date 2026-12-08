package im.zhaojun.zfile.core.util.container;

import im.zhaojun.zfile.core.util.StringUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 合并容器挂载信息与关键路径检查结果，生成包含真实挂载和虚拟行的挂载表。
 *
 * @author zhaojun
 */
@Component
public class MountTableAssembler {

    /**
     * 未挂载或不适用的关键路径单独展示，不附着到真实挂载行。
     * 外部数据库的闲置 db 目录仍可附着，避免其匿名卷被误报为数据丢失风险。
     */
    private static final Set<MountStatus> NON_ATTACHABLE_STATUS = Set.of(
            MountStatus.UNMOUNTED,
            MountStatus.NOT_APPLICABLE
    );

    /**
     * 关键路径排序优先级表：db 最高、log 次之、config 再次.
     */
    private static final List<String> CRITICAL_KEY_ORDER = List.of("db", "log", "config");

    /**
     * 装配统一挂载表.
     *
     * @param   mounts
     *          容器 bind 挂载列表，允许为空
     * @param   criticalPaths
     *          关键路径检查结果列表，允许为空
     * @return  合并、去重并排序后的统一挂载表行列表
     */
    public List<UnifiedMountRow> assemble(List<MountPoint> mounts, List<CriticalPath> criticalPaths) {
        // 真实行：以归一化容器路径为键，LinkedHashMap 保留首次出现顺序并对重复路径取首条
        Map<String, UnifiedMountRow> realRows = new LinkedHashMap<>();
        if (mounts != null) {
            for (MountPoint mp : mounts) {
                if (mp == null || mp.getPath() == null || mp.getPath().isBlank()) {
                    continue;
                }
                String key = normalizePath(mp.getPath());
                // 重复路径仅保留首条，后续同路径挂载忽略
                realRows.computeIfAbsent(key, k -> createRealRow(mp));
            }
        }

        // 虚拟行：以 critical:<key> 为键，保证同一关键路径至多一条虚拟行
        Map<String, UnifiedMountRow> virtualRows = new LinkedHashMap<>();
        if (criticalPaths != null) {
            for (CriticalPath cp : criticalPaths) {
                if (cp == null) {
                    continue;
                }
                UnifiedMountRow matched = isAttachableStatus(cp.getStatus())
                        ? findMatchedRow(realRows, cp)
                        : null;
                if (matched != null) {
                    // 命中真实行：追加标签（去重），合并修复建议
                    addTagIfAbsent(matched, createTag(cp));
                    matched.setSuggestion(mergeSuggestion(matched.getSuggestion(), cp.getSuggestion()));
                } else {
                    // 未命中或状态不可附着：生成 / 复用虚拟行
                    UnifiedMountRow vRow = virtualRows.computeIfAbsent(
                            "critical:" + cp.getKey(), k -> createVirtualRow(cp));
                    addTagIfAbsent(vRow, createTag(cp));
                    vRow.setSuggestion(mergeSuggestion(vRow.getSuggestion(), cp.getSuggestion()));
                }
            }
        }

        List<UnifiedMountRow> rows = new ArrayList<>(realRows.size() + virtualRows.size());
        rows.addAll(realRows.values());
        rows.addAll(virtualRows.values());
        sortRows(rows);
        return rows;
    }

    /**
     * 归一化容器路径：绝对路径按 {@link StringUtils#normalizeAbsolutePath(String)} 处理；
     * 相对路径和 Windows 形式的关键路径只去掉末尾 {@code '/'}，补上开头 {@code '/'} 会使其误匹配同名绝对路径的挂载点.
     *
     * @param   path
     *          原始路径
     * @return  归一化后的路径
     */
    private String normalizePath(String path) {
        return path.startsWith("/") ? StringUtils.normalizeAbsolutePath(path) : StringUtils.trimEndSlashes(path);
    }

    /**
     * 由 bind 挂载点构建一条真实行.
     *
     * @param   mp
     *          bind 挂载点
     * @return  对应的真实行（{@code virtual=false}，标签列表初始为空）
     */
    private UnifiedMountRow createRealRow(MountPoint mp) {
        UnifiedMountRow row = new UnifiedMountRow();
        row.setContainerPath(mp.getPath());
        row.setHostPath(mp.getMountRoot());
        row.setVolumeType(mp.getVolumeType() == null ? null : mp.getVolumeType().name());
        row.setFsType(mp.getFsType());
        row.setReadOnly(mp.isReadOnly());
        row.setVirtual(false);
        row.setSuggestion(null);
        row.setCriticalTags(new ArrayList<>());
        return row;
    }

    /**
     * 为无对应真实挂载的关键路径构建虚拟行，保留容器路径和建议，挂载属性留空。
     *
     * @param   cp
     *          关键路径检查结果
     * @return  对应的虚拟行（{@code virtual=true}）
     */
    private UnifiedMountRow createVirtualRow(CriticalPath cp) {
        UnifiedMountRow row = new UnifiedMountRow();
        row.setContainerPath(cp.getContainerPath());
        row.setHostPath(null);
        row.setVolumeType(null);
        row.setFsType(null);
        row.setReadOnly(null);
        row.setVirtual(true);
        row.setSuggestion(cp.getSuggestion());
        row.setCriticalTags(new ArrayList<>());
        return row;
    }

    /**
     * 由关键路径检查结果构建一个关键路径标签.
     *
     * @param   cp
     *          关键路径检查结果
     * @return  对应的关键路径标签
     */
    private CriticalTag createTag(CriticalPath cp) {
        CriticalTag tag = new CriticalTag();
        tag.setKey(cp.getKey());
        tag.setDisplayName(cp.getDisplayName());
        tag.setContainerPath(cp.getContainerPath());
        tag.setStatus(cp.getStatus() == null ? null : cp.getStatus().name());
        tag.setSeverity(cp.getSeverity() == null ? null : cp.getSeverity().name());
        return tag;
    }

    /**
     * 查找关键路径所属的挂载行：db / log 按目录匹配，config 按文件精确匹配。
     * 目录命中多个祖先挂载时取路径最长者，避免结果依赖输入顺序。
     *
     * @param   realRows
     *          真实行集合（键为归一化容器路径）
     * @param   cp
     *          关键路径检查结果
     * @return  命中的真实行（多命中取挂载路径最长者）；无命中时返回 null
     */
    private UnifiedMountRow findMatchedRow(Map<String, UnifiedMountRow> realRows, CriticalPath cp) {
        String target = cp.getContainerPath();
        if (target == null || target.isBlank()) {
            return null;
        }
        String normalizedTarget = normalizePath(target);
        boolean directory = isDirectoryCriticalPath(cp.getKey());
        UnifiedMountRow best = null;
        int bestLen = -1;
        for (UnifiedMountRow row : realRows.values()) {
            String mountPath = normalizePath(row.getContainerPath());
            boolean hit = directory
                    ? matchesDirectory(normalizedTarget, mountPath)
                    : matchesFile(normalizedTarget, mountPath);
            // 多命中时取归一化挂载路径最长者（最具体），不依赖输入顺序
            if (hit && mountPath.length() > bestLen) {
                best = row;
                bestLen = mountPath.length();
            }
        }
        return best;
    }

    /**
     * 判断关键路径是否按目录语义匹配.
     *
     * @param   key
     *          关键路径 key
     * @return  db / log 返回 true（目录），config 返回 false（文件）
     */
    private boolean isDirectoryCriticalPath(String key) {
        return "db".equals(key) || "log".equals(key);
    }

    /**
     * 判断给定状态是否允许将关键路径附着到真实行.
     *
     * @param   status
     *          关键路径挂载状态
     * @return  状态有效（不属于 UNMOUNTED / EXTERNAL_DB / NOT_APPLICABLE）返回 true
     */
    private boolean isAttachableStatus(MountStatus status) {
        return status != null && !NON_ATTACHABLE_STATUS.contains(status);
    }

    /**
     * 判断关键路径是否等于挂载点或为其子路径。
     * 子路径按目录分隔符匹配，避免 /data/db 误命中 /data/db2。
     *
     * @param   criticalPath
     *          归一化后的关键路径
     * @param   mountPath
     *          归一化后的挂载点路径
     * @return  命中返回 true
     */
    private boolean matchesDirectory(String criticalPath, String mountPath) {
        return criticalPath.equals(mountPath) || criticalPath.startsWith(mountPath + "/");
    }

    /**
     * 文件匹配：关键路径与挂载点精确相等（单文件 bind 场景）.
     *
     * @param   criticalPath
     *          归一化后的关键路径
     * @param   mountPath
     *          归一化后的挂载点路径
     * @return  命中返回 true
     */
    private boolean matchesFile(String criticalPath, String mountPath) {
        return criticalPath.equals(mountPath);
    }

    /**
     * 向行追加关键路径标签，已存在同 key 标签时跳过.
     *
     * @param   row
     *          目标行
     * @param   tag
     *          待追加标签
     */
    private void addTagIfAbsent(UnifiedMountRow row, CriticalTag tag) {
        for (CriticalTag exist : row.getCriticalTags()) {
            if (exist.getKey() != null && exist.getKey().equals(tag.getKey())) {
                return;
            }
        }
        row.getCriticalTags().add(tag);
    }

    /**
     * 去重合并两段修复建议，以换行拼接为多行字符串.
     *
     * @param   existing
     *          已有建议（可空）
     * @param   incoming
     *          新增建议（可空）
     * @return  合并后的多行建议；均为空时返回 null
     */
    private String mergeSuggestion(String existing, String incoming) {
        boolean hasExisting = existing != null && !existing.isBlank();
        boolean hasIncoming = incoming != null && !incoming.isBlank();
        if (!hasExisting) {
            return hasIncoming ? incoming : null;
        }
        if (!hasIncoming) {
            return existing;
        }
        // 已有建议按行拆分，新增建议已存在则不重复追加
        List<String> lines = new ArrayList<>(Arrays.asList(existing.split("\n")));
        if (lines.contains(incoming)) {
            return existing;
        }
        lines.add(incoming);
        return String.join("\n", lines);
    }

    /**
     * 关键路径行按 db、log、config 优先，多标签取最高优先级；其他行按路径长度降序，同级保留原顺序。
     *
     * @param   rows
     *          待排序行列表，原地排序
     */
    private void sortRows(List<UnifiedMountRow> rows) {
        rows.sort(Comparator
                // 有标签的排前（false < true，故未带标签取 true 排后）
                .comparing((UnifiedMountRow r) -> r.getCriticalTags().isEmpty())
                // 带标签行按关键路径最高优先级升序
                .thenComparingInt(this::criticalPriority)
                // 普通行按容器路径长度倒序（深路径优先）
                .thenComparing(this::pathLengthDesc));
    }

    /**
     * 计算行的关键路径排序优先级：取所含标签中的最高优先级（最小序号）.
     *
     * <p>无标签行返回 {@link Integer#MAX_VALUE}，排在带标签行之后。
     *
     * @param   row
     *          统一挂载表行
     * @return  关键路径优先级序号，越小越靠前
     */
    private int criticalPriority(UnifiedMountRow row) {
        int best = Integer.MAX_VALUE;
        for (CriticalTag tag : row.getCriticalTags()) {
            int idx = CRITICAL_KEY_ORDER.indexOf(tag.getKey());
            if (idx >= 0 && idx < best) {
                best = idx;
            }
        }
        return best;
    }

    /**
     * 计算容器路径长度的倒序排序键（越长越靠前）.
     *
     * @param   row
     *          统一挂载表行
     * @return  容器路径长度的负值
     */
    private int pathLengthDesc(UnifiedMountRow row) {
        String path = row.getContainerPath();
        return path == null ? 0 : -path.length();
    }

}