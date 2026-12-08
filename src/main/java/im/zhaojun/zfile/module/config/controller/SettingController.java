package im.zhaojun.zfile.module.config.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import cn.hutool.core.util.StrUtil;
import com.github.xiaoymin.knife4j.annotations.ApiOperationSupport;
import com.github.xiaoymin.knife4j.annotations.ApiSort;
import im.zhaojun.zfile.core.annotation.DemoDisable;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.ClientIpUtils;
import im.zhaojun.zfile.module.config.convert.SystemConfigConvert;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.model.request.*;
import im.zhaojun.zfile.module.config.model.result.*;
import im.zhaojun.zfile.module.config.service.AdminConfigValidationService;
import im.zhaojun.zfile.module.config.service.SiteConfigCustomizer;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.storage.model.result.TusStorageStatusResult;
import im.zhaojun.zfile.module.storage.tus.TusStorageInspector;
import im.zhaojun.zfile.module.storage.tus.TusUploadServiceManager;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.stream.Stream;

/**
 * 站点设定值接口
 *
 * @author zhaojun
 */
@Slf4j
@Tag(name = "站点设置模块")
@ApiSort(2)
@RestController
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class SettingController {

    private final SystemConfigService systemConfigService;

    private final SystemConfigConvert systemConfigConvert;

    private final AdminConfigValidationService adminConfigValidationService;

    private final SiteConfigCustomizer siteConfigCustomizer;

    private final HttpServletRequest httpServletRequest;

    @ApiOperationSupport(order = 1)
    @Operation(summary = "获取站点设置")
    @GetMapping("/config/site")
    public AjaxJson<SiteConfigResult> getSiteConfig() {
        SiteConfigResult result = systemConfigConvert.toSiteConfigResult(systemConfigService.getSystemConfig());
        return AjaxJson.getSuccessData(result);
    }

    @ApiOperationSupport(order = 2)
    @Operation(summary = "获取显示设置")
    @GetMapping("/config/view")
    public AjaxJson<ViewConfigResult> getViewConfig() {
        return AjaxJson.getSuccessData(systemConfigConvert.toViewConfigResult(systemConfigService.getSystemConfig()));
    }

    @ApiOperationSupport(order = 3)
    @Operation(summary = "获取登录与认证设置")
    @GetMapping("/config/security")
    public AjaxJson<SecurityConfigResult> getSecurityConfig() {
        return AjaxJson.getSuccessData(buildSecurityConfigResult(systemConfigService.getSystemConfig()));
    }

    @ApiOperationSupport(order = 4)
    @Operation(summary = "获取访客首页设置")
    @GetMapping("/config/guest")
    public AjaxJson<GuestConfigResult> getGuestConfig() {
        return AjaxJson.getSuccessData(systemConfigConvert.toGuestConfigResult(systemConfigService.getSystemConfig()));
    }

    @ApiOperationSupport(order = 5)
    @Operation(summary = "获取会话设置")
    @GetMapping("/config/session")
    public AjaxJson<SessionConfigResult> getSessionConfig() {
        return AjaxJson.getSuccessData(systemConfigConvert.toSessionConfigResult(systemConfigService.getSystemConfig()));
    }

    @ApiOperationSupport(order = 6)
    @Operation(summary = "获取访问控制设置")
    @GetMapping("/config/access")
    public AjaxJson<AccessConfigResult> getAccessConfig() {
        AccessConfigResult result = systemConfigConvert.toAccessConfigResult(systemConfigService.getSystemConfig());
        result.setCustomClientIpHeaders(ClientIpUtils.normalizeConfiguredHeaders(result.getCustomClientIpHeaders()));
        return AjaxJson.getSuccessData(result);
    }

    @ApiOperationSupport(order = 7)
    @Operation(summary = "获取直链设置")
    @GetMapping("/config/link")
    public AjaxJson<LinkConfigResult> getLinkConfig() {
        return AjaxJson.getSuccessData(systemConfigConvert.toLinkConfigResult(systemConfigService.getSystemConfig()));
    }

    @ApiOperationSupport(order = 8)
    @Operation(summary = "获取上传设置")
    @GetMapping("/config/upload")
    public AjaxJson<UploadConfigResult> getUploadConfig() {
        return AjaxJson.getSuccessData(systemConfigConvert.toUploadConfigResult(systemConfigService.getSystemConfig()));
    }

    @ApiOperationSupport(order = 10)
    @Operation(summary = "修改站点设置")
    @PutMapping("/config/site")
    @DemoDisable
    public AjaxJson<Void> updateSiteSetting(@Valid @RequestBody UpdateSiteSettingRequest settingRequest) {
        SystemConfigDTO systemConfigDTO = systemConfigConvert.toSystemConfigDTO(settingRequest);
        siteConfigCustomizer.beforeSiteSettingUpdate(systemConfigDTO);
        systemConfigService.updateSystemConfig(systemConfigDTO);
        return AjaxJson.getSuccess();
    }


    @ApiOperationSupport(order = 11)
    @Operation(summary = "修改显示设置")
    @PutMapping("/config/view")
    @DemoDisable
    public AjaxJson<Void> updateViewSetting(@Valid @RequestBody UpdateViewSettingRequest settingRequest) {
        SystemConfigDTO systemConfigDTO = systemConfigConvert.toSystemConfigDTO(settingRequest);
        systemConfigService.updateSystemConfig(systemConfigDTO);
        return AjaxJson.getSuccess();
    }

    @ApiOperationSupport(order = 12)
    @Operation(summary = "局部修改显示设置")
    @PatchMapping("/config/view")
    @DemoDisable
    public AjaxJson<Void> patchViewSetting(@Valid @RequestBody PatchViewConfigRequest settingRequest) {
        SystemConfigDTO systemConfigDTO = systemConfigConvert.toSystemConfigDTO(settingRequest);
        systemConfigService.updateSystemConfig(systemConfigDTO);
        return AjaxJson.getSuccess();
    }

    @ApiOperationSupport(order = 13)
    @Operation(summary = "修改登录与认证设置")
    @PutMapping("/config/security")
    @DemoDisable
    public AjaxJson<Void> updateSecuritySetting(@Valid @RequestBody UpdateSecuritySettingRequest settingRequest) {
        SystemConfigDTO currentConfig = systemConfigService.getSystemConfig();
        adminConfigValidationService.verifyLoginTurnstileConfigIfRequired(
                settingRequest,
                currentConfig,
                ClientIpUtils.getClientIp(httpServletRequest)
        );
        SystemConfigDTO systemConfigDTO = systemConfigConvert.toSystemConfigDTO(settingRequest);
        adminConfigValidationService.applySecuritySensitiveFields(settingRequest, systemConfigDTO);
        systemConfigService.updateSystemConfig(systemConfigDTO);
        return AjaxJson.getSuccess();
    }

    @Operation(summary = "保存登录安全整页设置")
    @PutMapping("/config/security-page")
    @DemoDisable
    public AjaxJson<Void> updateSecurityPage(@Valid @RequestBody UpdateSecurityPageRequest request) {
        adminConfigValidationService.validateSessionSetting(request.getSession());
        adminConfigValidationService.verifyLoginTurnstileConfigIfRequired(request.getSecurity(),
                systemConfigService.getSystemConfig(), ClientIpUtils.getClientIp(httpServletRequest));
        SystemConfigDTO config = systemConfigConvert.toSystemConfigDTO(request.getSecurity(), request.getSession());
        adminConfigValidationService.applySecuritySensitiveFields(request.getSecurity(), config);
        systemConfigService.updateSystemConfig(config);
        return AjaxJson.getSuccess();
    }

    @Operation(summary = "保存访问控制整页设置")
    @PutMapping("/config/access-page")
    @DemoDisable
    public AjaxJson<Void> updateAccessPage(@Valid @RequestBody UpdateAccessPageRequest request) {
        adminConfigValidationService.validateAccessSetting(request.getAccess(), httpServletRequest);
        SystemConfigDTO config = systemConfigConvert.toSystemConfigDTO(request.getGuest(), request.getAccess());
        systemConfigService.updateSystemConfig(config);
        return AjaxJson.getSuccess();
    }

    @ApiOperationSupport(order = 17)
    @Operation(summary = "修改直链设置")
    @PutMapping("/config/link")
    @DemoDisable
    public AjaxJson<Void> updateLinkSetting(@Valid @RequestBody UpdateLinkSettingRequest settingRequest) {
        adminConfigValidationService.validateLinkSetting(settingRequest);
        SystemConfigDTO systemConfigDTO = systemConfigConvert.toSystemConfigDTO(settingRequest);
        systemConfigService.updateSystemConfig(systemConfigDTO);
        return AjaxJson.getSuccess();
    }


    @ApiOperationSupport(order = 20)
    @Operation(summary = "修改上传设置")
    @PutMapping("/config/upload")
    @DemoDisable
    public AjaxJson<Void> updateTusSetting(@Valid @RequestBody UpdateUploadSettingRequest updateUploadSettingRequest) {
        adminConfigValidationService.validateUploadSetting(updateUploadSettingRequest, systemConfigService.getSystemConfig());
        SystemConfigDTO systemConfigDTO = systemConfigConvert.toSystemConfigDTO(updateUploadSettingRequest);
        systemConfigService.updateSystemConfig(systemConfigDTO);
        return AjaxJson.getSuccess();
    }

    @ApiOperationSupport(order = 26)
    @Operation(summary = "检查 tus 缓存目录", description = "以当前运行账户检查已保存的 tus 缓存目录能否写入上传数据和锁文件")
    @GetMapping("/config/upload/tusStorageStatus")
    public AjaxJson<TusStorageStatusResult> getTusStorageStatus() {
        return AjaxJson.getSuccessData(TusStorageInspector.inspect(systemConfigService.getSystemConfig().getTusStoragePath()));
    }

    /**
     * 获取 tus 上传缓存目录占用大小（字节）.
     *
     * @return  tus 上传缓存目录占用大小（字节）
     */
    @ApiOperationSupport(order = 21)
    @Operation(summary = "获取 tus 缓存目录占用大小", description = "统计当前配置的 tus 缓存目录占用磁盘空间大小（字节）")
    @GetMapping("/config/upload/tusStorageSize")
    public AjaxJson<Long> getTusStoragePathSize() {
        SystemConfigDTO systemConfigDTO = systemConfigService.getSystemConfig();
        String tusStoragePath = TusUploadServiceManager.resolveStoragePath(systemConfigDTO.getTusStoragePath());
        Path path = Paths.get(tusStoragePath);

        long startTime = System.currentTimeMillis();
        long size = 0L;

        if (Files.notExists(path)) {
            log.info("tus 缓存目录不存在，返回占用大小为 0，路径: {}", tusStoragePath);
        } else if (!Files.isDirectory(path)) {
            try {
                size = Files.size(path);
                log.warn("tus 缓存路径不是目录，按单个文件统计大小，路径: {}，大小: {} 字节", tusStoragePath, size);
            } catch (IOException e) {
                log.error("统计 tus 缓存路径占用大小失败，路径: {}", tusStoragePath, e);
                throw new SystemException("统计 tus 缓存目录占用大小失败");
            }
        } else {
            try (Stream<Path> paths = Files.walk(path)) {
                size = paths
                        .filter(Files::isRegularFile)
                        .mapToLong(p -> {
                            try {
                                return Files.size(p);
                            } catch (IOException e) {
                                log.warn("统计 tus 缓存目录文件大小失败，文件: {}", p, e);
                                return 0L;
                            }
                        })
                        .sum();
            } catch (IOException e) {
                log.error("统计 tus 缓存目录占用大小失败，路径: {}", tusStoragePath, e);
                throw new SystemException("统计 tus 缓存目录占用大小失败");
            }
        }

        long cost = System.currentTimeMillis() - startTime;
        log.info("统计 tus 缓存目录占用大小完成，路径: {}，大小: {} 字节，耗时: {} ms", tusStoragePath, size, cost);

        return AjaxJson.getSuccessData(size);
    }

    @ApiOperationSupport(order = 22)
    @Operation(summary = "获取分享设置")
    @GetMapping("/config/share")
    public AjaxJson<ShareConfigResult> getShareConfig() {
        return AjaxJson.getSuccessData(systemConfigConvert.toShareConfigResult(systemConfigService.getSystemConfig()));
    }

    @ApiOperationSupport(order = 23)
    @Operation(summary = "修改分享设置")
    @PutMapping("/config/share")
    @DemoDisable
    public AjaxJson<Void> updateShareConfig(@Valid @RequestBody UpdateShareConfigRequest settingRequest) {
        adminConfigValidationService.validateShareSetting(settingRequest);
        SystemConfigDTO systemConfigDTO = systemConfigConvert.toSystemConfigDTO(settingRequest);
        systemConfigService.updateSystemConfig(systemConfigDTO);
        return AjaxJson.getSuccess();
    }

    /**
     * 局部更新仪表盘区块排序，所有管理员共享同一配置。
     *
     * @param   settingRequest
     *          仪表盘区块排序请求参数
     * @return  无数据的成功响应
     */
    @ApiOperationSupport(order = 24)
    @Operation(summary = "修改仪表盘区块排序")
    @PutMapping("/config/dashboard-order")
    @DemoDisable
    public AjaxJson<Void> updateDashboardOrder(@Valid @RequestBody UpdateDashboardOrderRequest settingRequest) {
        SystemConfigDTO systemConfigDTO = new SystemConfigDTO();
        systemConfigDTO.setDashboardSectionOrder(settingRequest.getDashboardSectionOrder());
        systemConfigService.updateSystemConfig(systemConfigDTO);
        return AjaxJson.getSuccess();
    }

    @ApiOperationSupport(order = 25)
    @Operation(summary = "修改监控显示设置")
    @PutMapping("/config/monitor-setting")
    @DemoDisable
    public AjaxJson<Void> updateMonitorSetting(@Valid @RequestBody UpdateMonitorSettingRequest request) {
        SystemConfigDTO systemConfigDTO = systemConfigConvert.toSystemConfigDTO(request);
        systemConfigService.updateSystemConfig(systemConfigDTO);
        return AjaxJson.getSuccess();
    }

    @ApiOperationSupport(order = 28)
    @Operation(summary = "修改文件收藏设置")
    @PutMapping("/config/favorite-setting")
    @DemoDisable
    public AjaxJson<Void> updateFavoriteSetting(@Valid @RequestBody UpdateFavoriteSettingRequest request) {
        SystemConfigDTO systemConfigDTO = systemConfigConvert.toSystemConfigDTO(request);
        systemConfigService.updateSystemConfig(systemConfigDTO);
        return AjaxJson.getSuccess();
    }

    private SecurityConfigResult buildSecurityConfigResult(SystemConfigDTO systemConfigDTO) {
        SecurityConfigResult result = systemConfigConvert.toSecurityConfigResult(systemConfigDTO);
        result.setLoginTurnstileSecretConfigured(StrUtil.isNotBlank(systemConfigDTO.getLoginTurnstileSecretKey()));
        return result;
    }

}