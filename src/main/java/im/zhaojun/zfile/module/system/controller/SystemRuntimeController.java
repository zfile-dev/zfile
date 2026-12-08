package im.zhaojun.zfile.module.system.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.container.ContainerEnvDetector;
import im.zhaojun.zfile.core.util.container.CriticalPath;
import im.zhaojun.zfile.core.util.container.CriticalPathInspector;
import im.zhaojun.zfile.core.util.container.DirSizeCalculator;
import im.zhaojun.zfile.core.util.container.MountPoint;
import im.zhaojun.zfile.core.util.container.MountTableAssembler;
import im.zhaojun.zfile.module.system.model.result.DbVacuumResult;
import im.zhaojun.zfile.module.system.model.result.RuntimeEnvResult;
import im.zhaojun.zfile.module.system.service.DbMaintenanceService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.log.util.AuditValueFormatter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 查询系统运行环境与关键路径挂载状态。
 *
 * @author zhaojun
 */
@Slf4j
@Tag(name = "系统运行时环境")
@RestController
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin/system")
@RequiredArgsConstructor
public class SystemRuntimeController {

    private final ContainerEnvDetector containerEnvDetector;

    private final CriticalPathInspector criticalPathInspector;

    private final MountTableAssembler mountTableAssembler;

    private final DirSizeCalculator dirSizeCalculator;

    private final DbMaintenanceService dbMaintenanceService;

    private final AuditLogService auditLogService;

    /**
     * 需要计算目录占用大小的关键路径 key 集合.
     *
     * <p>仅 db / log 两类小体量目录纳入统计；config 是单文件、storage 是海量存储目录，
     * 一律不在此遍历，避免拖慢 runtime-env 接口。
     */
    private static final Set<String> DIR_SIZE_KEYS = Set.of("db", "log");

    @Operation(summary = "获取运行时环境信息", description = "返回容器探测结果、宿主 bind 挂载列表与关键路径检查结果")
    @GetMapping("/runtime-env")
    public AjaxJson<RuntimeEnvResult> runtimeEnv() {
        // 复用同一次请求获取的挂载列表与关键路径检查结果，避免重复探测
        List<MountPoint> bindMounts = containerEnvDetector.getBindMounts();
        List<CriticalPath> criticalPaths = criticalPathInspector.inspect();

        RuntimeEnvResult result = new RuntimeEnvResult();
        result.setInContainer(containerEnvDetector.isInContainer());
        result.setRuntime(containerEnvDetector.getRuntime());
        result.setDbType(dbMaintenanceService.getDatabaseProductNameForDisplay());
        result.setBindMounts(toMountItems(bindMounts));
        result.setCriticalPaths(toCriticalPathItems(criticalPaths));
        result.setUnifiedMountRows(mountTableAssembler.assemble(bindMounts, criticalPaths));
        return AjaxJson.getSuccessData(result);
    }

    @Operation(summary = "下载当前外置配置文件",
            description = "返回容器内当前生效的 application.properties；用于未挂载场景下下载后再 -v 映射持久化")
    @GetMapping("/config-file/download")
    public ResponseEntity<org.springframework.core.io.Resource> downloadConfigFile() {
        String configPath = criticalPathInspector.resolveConfigFilePath();
        if (configPath == null) {
            // 未使用外置配置文件（全部 classpath），无可下载文件
            auditLogService.fail(AuditLogActionEnum.CONFIG_FILE_DOWNLOAD, "CONFIG_FILE", null,
                    null, "下载当前外置配置文件失败",
                    AuditValueFormatter.detail("reason", ErrorCode.BIZ_CONFIG_FILE_NOT_EXIST.getCode()));
            throw new BizException(ErrorCode.BIZ_CONFIG_FILE_NOT_EXIST);
        }
        Path path = Paths.get(configPath);
        if (!Files.isRegularFile(path) || !Files.isReadable(path)) {
            // 仅告知文件不存在/不可读，不回显底层异常与完整路径，避免泄露部署细节
            String fileName = path.getFileName() == null ? null : path.getFileName().toString();
            auditLogService.fail(AuditLogActionEnum.CONFIG_FILE_DOWNLOAD, "CONFIG_FILE", fileName,
                    fileName, "下载当前外置配置文件失败",
                    AuditValueFormatter.detail("reason", ErrorCode.BIZ_CONFIG_FILE_NOT_EXIST.getCode()));
            throw new BizException(ErrorCode.BIZ_CONFIG_FILE_NOT_EXIST);
        }
        // 管理端主动拉取生效配置：低频且涉及配置文件，记录审计；仅记路径，不输出文件内容
        log.info("管理端下载外置配置文件, path={}", configPath);
        String fileName = path.getFileName().toString();
        auditLogService.success(AuditLogActionEnum.CONFIG_FILE_DOWNLOAD, "CONFIG_FILE", fileName,
                fileName, "下载当前外置配置文件");
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileName + "\"")
                .body(new FileSystemResource(path));
    }

    @Operation(summary = "压缩数据库(VACUUM)",
            description = "仅支持 SQLite：重写整库回收已删除数据占用的碎片空间。执行期间会独占写、阻塞写操作，"
                    + "大库耗时较长；非 SQLite 数据库将被拒绝；并发触发时第二个请求直接拒绝")
    @PostMapping("/db/vacuum")
    @DemoDisable
    public AjaxJson<DbVacuumResult> vacuumDb() {
        String databaseProduct = dbMaintenanceService.getDatabaseProductNameForDisplay();
        try {
            DbVacuumResult result = dbMaintenanceService.vacuumSqlite();
            auditLogService.success(AuditLogActionEnum.DATABASE_VACUUM, "DATABASE", databaseProduct,
                    databaseProduct, "压缩 SQLite 数据库", AuditValueFormatter.detail(
                            "beforeBytes", result.getBeforeBytes(),
                            "afterBytes", result.getAfterBytes(),
                            "reclaimedBytes", result.getReclaimedBytes(),
                            "durationMs", result.getDurationMs()));
            return AjaxJson.getSuccessData(result);
        } catch (RuntimeException e) {
            auditLogService.fail(AuditLogActionEnum.DATABASE_VACUUM, "DATABASE", databaseProduct,
                    databaseProduct, "压缩 SQLite 数据库失败",
                    AuditValueFormatter.detailWithMessage(AuditValueFormatter.detail(), e.getMessage()));
            throw e;
        }
    }

    private List<RuntimeEnvResult.MountItem> toMountItems(List<MountPoint> mounts) {
        List<RuntimeEnvResult.MountItem> list = new ArrayList<>(mounts.size());
        for (MountPoint mp : mounts) {
            RuntimeEnvResult.MountItem item = new RuntimeEnvResult.MountItem();
            item.setPath(mp.getPath());
            item.setFsType(mp.getFsType());
            item.setReadOnly(mp.isReadOnly());
            item.setVolumeType(mp.getVolumeType() == null ? null : mp.getVolumeType().name());
            item.setHostPath(mp.getMountRoot());
            list.add(item);
        }
        return list;
    }

    private List<RuntimeEnvResult.CriticalPathItem> toCriticalPathItems(List<CriticalPath> paths) {
        List<RuntimeEnvResult.CriticalPathItem> list = new ArrayList<>(paths.size());
        for (CriticalPath cp : paths) {
            RuntimeEnvResult.CriticalPathItem item = new RuntimeEnvResult.CriticalPathItem();
            item.setKey(cp.getKey());
            item.setDisplayName(cp.getDisplayName());
            item.setContainerPath(cp.getContainerPath());
            item.setStatus(cp.getStatus().name());
            item.setSeverity(cp.getSeverity().name());
            item.setSuggestion(cp.getSuggestion());
            // 仅对 db / log 目录计算占用大小；containerPath 为空（如外部库 / NOT_APPLICABLE）时跳过
            if (DIR_SIZE_KEYS.contains(cp.getKey()) && cp.getContainerPath() != null) {
                Long sizeBytes = dirSizeCalculator.sizeBytes(cp.getKey(), cp.getContainerPath());
                item.setSizeBytes(sizeBytes);
                item.setSizeReadable(dirSizeCalculator.readable(sizeBytes));
            }
            list.add(item);
        }
        return list;
    }

}