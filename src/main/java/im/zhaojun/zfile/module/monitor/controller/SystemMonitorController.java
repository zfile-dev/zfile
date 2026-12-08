package im.zhaojun.zfile.module.monitor.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.stp.StpUtil;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.monitor.model.enums.MonitorTrendRange;
import im.zhaojun.zfile.module.monitor.model.result.BuildInfoResult;
import im.zhaojun.zfile.module.monitor.model.result.DockerMetadataResult;
import im.zhaojun.zfile.module.monitor.model.result.MonitorTrendPoint;
import im.zhaojun.zfile.module.monitor.model.result.SystemMonitorResult;
import im.zhaojun.zfile.module.monitor.service.BuildInfoProvider;
import im.zhaojun.zfile.module.monitor.service.DockerMetadataService;
import im.zhaojun.zfile.module.monitor.service.SystemMonitorService;
import im.zhaojun.zfile.module.monitor.service.SystemMonitorStreamService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/**
 * 系统监控控制器
 *
 * @author zhaojun
 */
@Slf4j
@Tag(name = "系统监控模块")
@ApiSort(99)
@RestController
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin/monitor")
public class SystemMonitorController {

    private final SystemMonitorService systemMonitorService;

    private final SystemMonitorStreamService systemMonitorStreamService;

    private final DockerMetadataService dockerMetadataService;

    private final BuildInfoProvider buildInfoProvider;

    public SystemMonitorController(SystemMonitorService systemMonitorService,
                                   SystemMonitorStreamService systemMonitorStreamService,
                                   DockerMetadataService dockerMetadataService, BuildInfoProvider buildInfoProvider) {
        this.systemMonitorService = systemMonitorService;
        this.systemMonitorStreamService = systemMonitorStreamService;
        this.dockerMetadataService = dockerMetadataService;
        this.buildInfoProvider = buildInfoProvider;
    }

    @ApiOperationSupport(order = 1)
    @Operation(summary = "获取系统监控信息",
            description = "获取系统 CPU、内存、网络、进程等监控信息及高频缓冲（默认近 10 分钟，每 5 秒一个采样点）的趋势数据")
    @GetMapping("/info")
    public AjaxJson<SystemMonitorResult> getMonitorInfo() {
        SystemMonitorResult result = systemMonitorService.getMonitorInfo();
        return AjaxJson.getSuccessData(result);
    }

    @Operation(summary = "订阅系统监控更新", description = "按页面刷新间隔推送监控数据；首次订阅可获取完整快照，后续仅推送当前指标和新增趋势点")
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> stream(
            @RequestParam(defaultValue = "10") int interval,
            @RequestParam(defaultValue = "true") boolean snapshot) {
        SseEmitter emitter = systemMonitorStreamService.subscribe(StpUtil.getTokenValue(), interval, snapshot);
        return ResponseEntity.ok()
                .header("Cache-Control", "no-cache, no-transform")
                .header("X-Accel-Buffering", "no")
                .body(emitter);
    }

    @ApiOperationSupport(order = 2)
    @Operation(summary = "按时间范围获取监控趋势数据",
            description = "供前端弹窗\"查看大图\"按需调用。range=recent 返回高频缓冲（5s 粒度，等价 /info.trend）；"
                    + "1h/6h/24h 返回聚合历史（1min 粒度）对应时间区间；all 返回全部聚合历史。"
                    + "传入 start/end（毫秒时间戳）时走自定义区间，从聚合历史缓冲中裁剪 [start, end]，"
                    + "但受内存缓冲硬限制：仅保留最近 7 天且重启清零，"
                    + "完全超出缓冲范围的区间返回空列表，不支持任意历史区间")
    @GetMapping("/trend")
    public AjaxJson<List<MonitorTrendPoint>> getMonitorTrend(
            @Parameter(description = "时间范围：recent / 1h / 6h / 24h / all", example = "recent")
            @RequestParam(value = "range", required = false, defaultValue = "recent") String range,
            @Parameter(description = "自定义区间起始毫秒时间戳，与 start/end 一起优先于 range", example = "1703232000000")
            @RequestParam(value = "start", required = false) Long start,
            @Parameter(description = "自定义区间结束毫秒时间戳，与 start/end 一起优先于 range", example = "1703235600000")
            @RequestParam(value = "end", required = false) Long end) {
        // 传入 start/end 任一时走自定义区间，受内存聚合历史缓冲保留期限制（超出范围返回空）
        if (start != null || end != null) {
            if (start != null && end != null && start > end) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "趋势查询起始时间不能晚于结束时间");
            }
            List<MonitorTrendPoint> customTrend = systemMonitorService.getTrend(start, end);
            return AjaxJson.getSuccessData(customTrend);
        }
        MonitorTrendRange trendRange = MonitorTrendRange.fromValue(range);
        if (trendRange == null) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "不支持的趋势时间范围: " + range);
        }
        List<MonitorTrendPoint> trend = systemMonitorService.getTrend(trendRange);
        return AjaxJson.getSuccessData(trend);
    }

    @ApiOperationSupport(order = 3)
    @Operation(summary = "获取 Docker 容器元数据",
            description = "通过 docker.sock 反查本容器的 image / containerName / mounts 等元数据；未挂载 sock 时返回 available=false 与运维提示")
    @GetMapping("/docker-meta")
    public AjaxJson<DockerMetadataResult> getDockerMetadata() {
        DockerMetadataResult result = dockerMetadataService.getDockerMetadata();
        return AjaxJson.getSuccessData(result);
    }

    @ApiOperationSupport(order = 5)
    @Operation(summary = "获取后端构建信息",
            description = "后端版本号、git 短提交号、git 提交时间、构建时间；构建期由 git-commit-id "
                    + "生成，进程内静态缓存，无 git.properties 时各字段为 unknown")
    @GetMapping("/build-info")
    public AjaxJson<BuildInfoResult> getBuildInfo() {
        return AjaxJson.getSuccessData(buildInfoProvider.get());
    }

}