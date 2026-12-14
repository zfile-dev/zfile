package im.zhaojun.zfile.module.config.service;

import cn.hutool.core.util.StrUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.ClientIpUtils;
import im.zhaojun.zfile.module.config.convert.SystemConfigConvert;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.model.request.PatchViewConfigRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateAccessPageRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateAccessSettingRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateDashboardOrderRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateFavoriteSettingRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateGuestConfigRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateLinkSettingRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateMonitorSettingRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateSecurityPageRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateSecuritySettingRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateSessionConfigRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateShareConfigRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateSiteSettingRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateUploadSettingRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateViewSettingRequest;
import im.zhaojun.zfile.module.config.model.result.AccessConfigResult;
import im.zhaojun.zfile.module.config.model.result.GuestConfigResult;
import im.zhaojun.zfile.module.config.model.result.LinkConfigResult;
import im.zhaojun.zfile.module.config.model.result.SecurityConfigResult;
import im.zhaojun.zfile.module.config.model.result.SessionConfigResult;
import im.zhaojun.zfile.module.config.model.result.ShareConfigResult;
import im.zhaojun.zfile.module.config.model.result.SiteConfigResult;
import im.zhaojun.zfile.module.config.model.result.UploadConfigResult;
import im.zhaojun.zfile.module.config.model.result.ViewConfigResult;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 后台系统配置读写编排服务，供管理端 REST 控制器与 MCP 配置分组共用校验、转换与提交规则。
 */
@Service
@RequiredArgsConstructor
public class AdminConfigApplicationService {

    private final SystemConfigService systemConfigService;

    private final SystemConfigConvert systemConfigConvert;

    private final AdminConfigValidationService adminConfigValidationService;

    private final SiteConfigCustomizer siteConfigCustomizer;

    public SiteConfigResult getSiteConfig() {
        return systemConfigConvert.toSiteConfigResult(systemConfigService.getSystemConfig());
    }

    public ViewConfigResult getViewConfig() {
        return systemConfigConvert.toViewConfigResult(systemConfigService.getSystemConfig());
    }

    public SecurityConfigResult getSecurityConfig() {
        SystemConfigDTO config = systemConfigService.getSystemConfig();
        SecurityConfigResult result = systemConfigConvert.toSecurityConfigResult(config);
        result.setLoginTurnstileSecretConfigured(StrUtil.isNotBlank(config.getLoginTurnstileSecretKey()));
        return result;
    }

    public GuestConfigResult getGuestConfig() {
        return systemConfigConvert.toGuestConfigResult(systemConfigService.getSystemConfig());
    }

    public SessionConfigResult getSessionConfig() {
        return systemConfigConvert.toSessionConfigResult(systemConfigService.getSystemConfig());
    }

    public AccessConfigResult getAccessConfig() {
        AccessConfigResult result = systemConfigConvert.toAccessConfigResult(systemConfigService.getSystemConfig());
        result.setCustomClientIpHeaders(ClientIpUtils.normalizeConfiguredHeaders(result.getCustomClientIpHeaders()));
        return result;
    }

    public LinkConfigResult getLinkConfig() {
        return systemConfigConvert.toLinkConfigResult(systemConfigService.getSystemConfig());
    }

    public UploadConfigResult getUploadConfig() {
        return systemConfigConvert.toUploadConfigResult(systemConfigService.getSystemConfig());
    }

    public ShareConfigResult getShareConfig() {
        return systemConfigConvert.toShareConfigResult(systemConfigService.getSystemConfig());
    }

    public void updateSiteSetting(UpdateSiteSettingRequest request) {
        SystemConfigDTO update = systemConfigConvert.toSystemConfigDTO(request);
        siteConfigCustomizer.beforeSiteSettingUpdate(update);
        systemConfigService.updateSystemConfig(update);
    }

    public void updateViewSetting(UpdateViewSettingRequest request) {
        SystemConfigDTO update = systemConfigConvert.toSystemConfigDTO(request);
        if (request.getOnlyOfficeCallbackBaseUrl() != null) {
            update.setOnlyOfficeCallbackBaseUrl(adminConfigValidationService.normalizeOnlyOfficeCallbackBaseUrl(
                    request.getOnlyOfficeCallbackBaseUrl()));
        }
        systemConfigService.updateSystemConfig(update);
    }

    public void patchViewSetting(PatchViewConfigRequest request) {
        systemConfigService.updateSystemConfig(systemConfigConvert.toSystemConfigDTO(request));
    }

    public void updateSecuritySetting(UpdateSecuritySettingRequest request, String clientIp) {
        verifySecurityChanges(request, clientIp);
        SystemConfigDTO update = systemConfigConvert.toSystemConfigDTO(request);
        adminConfigValidationService.applySecuritySensitiveFields(request, update);
        systemConfigService.updateSystemConfig(update);
    }

    public void updateSecurityPage(UpdateSecurityPageRequest request, String clientIp) {
        adminConfigValidationService.validateSessionSetting(request.getSession());
        verifySecurityChanges(request.getSecurity(), clientIp);
        SystemConfigDTO update = systemConfigConvert.toSystemConfigDTO(request.getSecurity(), request.getSession());
        adminConfigValidationService.applySecuritySensitiveFields(request.getSecurity(), update);
        systemConfigService.updateSystemConfig(update);
    }

    public void updateSessionSetting(UpdateSessionConfigRequest request) {
        UpdateSessionConfigRequest toValidate = request;
        if (request.getSessionExpireOptions() == null || request.getSessionExpireDefault() == null) {
            SystemConfigDTO current = systemConfigService.getSystemConfig();
            UpdateSessionConfigRequest merged = new UpdateSessionConfigRequest();
            List<Integer> options = request.getSessionExpireOptions() != null
                    ? request.getSessionExpireOptions()
                    : current.getSessionExpireOptions();
            Integer defaultValue = request.getSessionExpireDefault() != null
                    ? request.getSessionExpireDefault()
                    : current.getSessionExpireDefault();
            if (options == null || options.isEmpty() || defaultValue == null) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "会话有效期选项与默认时长不能为空");
            }
            merged.setSessionExpireOptions(options);
            merged.setSessionExpireDefault(defaultValue);
            toValidate = merged;
        }
        adminConfigValidationService.validateSessionSetting(toValidate);
        systemConfigService.updateSystemConfig(systemConfigConvert.toSystemConfigDTO(toValidate));
    }

    public void updateGuestSetting(UpdateGuestConfigRequest request) {
        systemConfigService.updateSystemConfig(systemConfigConvert.toSystemConfigDTO(request));
    }

    public void updateAccessSetting(UpdateAccessSettingRequest request, HttpServletRequest httpRequest) {
        validateAccessChanges(request, httpRequest);
        systemConfigService.updateSystemConfig(systemConfigConvert.toSystemConfigDTO(request));
    }

    private void validateAccessChanges(UpdateAccessSettingRequest request, HttpServletRequest httpRequest) {
        boolean headers = request.getCustomClientIpHeaders() != null;
        boolean proxies = request.getTrustedProxyCidrs() != null;
        if (headers && proxies) {
            adminConfigValidationService.validateAccessSetting(request, httpRequest);
            return;
        }
        adminConfigValidationService.validateAccessBlocklists(request);
        if (!headers && !proxies) {
            return;
        }

        // 代理范围和请求头必须联合校验，但只回写本次提交的字段。
        SystemConfigDTO current = systemConfigService.getSystemConfig();
        UpdateAccessSettingRequest merged = new UpdateAccessSettingRequest();
        merged.setCustomClientIpHeaders(headers ? request.getCustomClientIpHeaders() : current.getCustomClientIpHeaders());
        merged.setTrustedProxyCidrs(proxies ? request.getTrustedProxyCidrs() : current.getTrustedProxyCidrs());
        adminConfigValidationService.validateClientIpSetting(merged, httpRequest);
        if (headers) {
            request.setCustomClientIpHeaders(merged.getCustomClientIpHeaders());
        } else {
            request.setTrustedProxyCidrs(merged.getTrustedProxyCidrs());
        }
    }

    public void updateAccessPage(UpdateAccessPageRequest request, HttpServletRequest httpRequest) {
        validateAccessChanges(request.getAccess(), httpRequest);
        SystemConfigDTO update = systemConfigConvert.toSystemConfigDTO(request.getGuest(), request.getAccess());
        systemConfigService.updateSystemConfig(update);
    }

    public void updateLinkSetting(UpdateLinkSettingRequest request) {
        adminConfigValidationService.validateLinkSetting(request);
        if (Boolean.TRUE.equals(request.getShowPathLink()) && request.getDirectLinkPrefix() == null) {
            adminConfigValidationService.validateDirectLinkPrefix(systemConfigService.getSystemConfig().getDirectLinkPrefix());
        }
        systemConfigService.updateSystemConfig(systemConfigConvert.toSystemConfigDTO(request));
    }

    public void updateUploadSetting(UpdateUploadSettingRequest request) {
        adminConfigValidationService.validateUploadSetting(request, systemConfigService.getSystemConfig());
        systemConfigService.updateSystemConfig(systemConfigConvert.toSystemConfigDTO(request));
    }

    public void updateShareConfig(UpdateShareConfigRequest request) {
        adminConfigValidationService.validateShareSetting(request);
        systemConfigService.updateSystemConfig(systemConfigConvert.toSystemConfigDTO(request));
    }

    public void updateDashboardOrder(UpdateDashboardOrderRequest request) {
        siteConfigCustomizer.validateDashboardOrderUpdate();
        SystemConfigDTO update = new SystemConfigDTO();
        update.setDashboardSectionOrder(request.getDashboardSectionOrder());
        systemConfigService.updateSystemConfig(update);
    }

    public void updateMonitorSetting(UpdateMonitorSettingRequest request) {
        systemConfigService.updateSystemConfig(systemConfigConvert.toSystemConfigDTO(request));
    }

    public void updateFavoriteSetting(UpdateFavoriteSettingRequest request) {
        systemConfigService.updateSystemConfig(systemConfigConvert.toSystemConfigDTO(request));
    }

    private void verifySecurityChanges(UpdateSecuritySettingRequest request, String clientIp) {
        if (request.getLoginTurnstileEnable() != null
                || request.getLoginTurnstileSiteKey() != null
                || request.getLoginTurnstileSecretKey() != null
                || request.getClearLoginTurnstileSecretKey() != null
                || request.getLoginTurnstileToken() != null) {
            adminConfigValidationService.verifyLoginTurnstileConfigIfRequired(
                    request, systemConfigService.getSystemConfig(), clientIp);
        }
    }

}