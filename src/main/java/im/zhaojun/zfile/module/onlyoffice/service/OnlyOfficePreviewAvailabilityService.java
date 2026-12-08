package im.zhaojun.zfile.module.onlyoffice.service;

import cn.hutool.crypto.digest.DigestUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.RequestHolder;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.diagnostic.model.enums.DiagnosticStatus;
import im.zhaojun.zfile.module.diagnostic.service.PreviewAddressAnalyzer;
import im.zhaojun.zfile.module.diagnostic.service.PreviewReverseAccessProbe;
import im.zhaojun.zfile.module.diagnostic.service.PreviewReverseAccessProbe.ReverseAccessResult;
import im.zhaojun.zfile.module.onlyoffice.model.result.OnlyOfficeConfigTestResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 实测 OnlyOffice 服务、密钥和反向访问能力，成功结果可消除静态地址分析的误判。
 * 探测按服务地址、后端地址和密钥短期缓存，配置无效、探测失败或异常时阻断预览。
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class OnlyOfficePreviewAvailabilityService {

    private static final long PROBE_CACHE_TTL_MILLIS = 30_000;

    private final SystemConfigService systemConfigService;

    private final PreviewAddressAnalyzer previewAddressAnalyzer;

    private final OnlyOfficeConfigTestService onlyOfficeConfigTestService;

    private final PreviewReverseAccessProbe previewReverseAccessProbe;

    public OnlyOfficePreviewAvailabilityService(SystemConfigService systemConfigService,
                                                PreviewAddressAnalyzer previewAddressAnalyzer,
                                                OnlyOfficeConfigTestService onlyOfficeConfigTestService,
                                                PreviewReverseAccessProbe previewReverseAccessProbe) {
        this.systemConfigService = systemConfigService;
        this.previewAddressAnalyzer = previewAddressAnalyzer;
        this.onlyOfficeConfigTestService = onlyOfficeConfigTestService;
        this.previewReverseAccessProbe = previewReverseAccessProbe;
    }

    private final Object probeLock = new Object();

    private volatile CachedAvailability cachedAvailability;

    /**
     * 实测当前 OnlyOffice 配置是否存在确定性的预览阻断问题.
     *
     * @throws BizException 当当前配置明确无法用于前台预览时抛出通用业务异常
     */
    public void verify() {
        SystemConfigDTO systemConfig = systemConfigService.getSystemConfig();
        String serviceUrl = systemConfig.getOnlyOfficeUrl();
        String backendUrl = systemConfigService.getAxiosFromDomainOrSetting();
        PreviewAddressAnalyzer.PreviewAddressAssessment assessment = previewAddressAnalyzer.assess(
                "OnlyOffice",
                serviceUrl,
                backendUrl,
                RequestHolder.getOriginAddress(),
                true);

        if (!assessment.service().valid() || !assessment.backend().valid() || isMixedContent(assessment)) {
            throw new BizException(ErrorCode.BIZ_ONLYOFFICE_PREVIEW_UNAVAILABLE);
        }

        try {
            if (hasBlockingIssue(serviceUrl, systemConfig.getOnlyOfficeSecret(), backendUrl, assessment)) {
                throw new BizException(ErrorCode.BIZ_ONLYOFFICE_PREVIEW_UNAVAILABLE);
            }
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.warn("OnlyOffice 前台预览预检异常, serviceHost={}, backendHost={}, exception={}",
                    assessment.service().host(), assessment.backend().host(), e.getClass().getSimpleName());
            throw new BizException(ErrorCode.BIZ_ONLYOFFICE_PREVIEW_UNAVAILABLE);
        }
    }

    private boolean hasBlockingIssue(String serviceUrl, String secret, String backendUrl,
                                     PreviewAddressAnalyzer.PreviewAddressAssessment assessment) {
        String fingerprint = buildFingerprint(serviceUrl, secret, backendUrl);
        long now = System.currentTimeMillis();
        CachedAvailability snapshot = cachedAvailability;
        if (snapshot != null && snapshot.matches(fingerprint, now)) {
            return snapshot.blocked();
        }

        synchronized (probeLock) {
            now = System.currentTimeMillis();
            snapshot = cachedAvailability;
            if (snapshot != null && snapshot.matches(fingerprint, now)) {
                return snapshot.blocked();
            }

            boolean blocked = executeActualCheck(serviceUrl, secret, backendUrl, assessment);
            cachedAvailability = new CachedAvailability(
                    fingerprint, blocked, System.currentTimeMillis() + PROBE_CACHE_TTL_MILLIS);
            return blocked;
        }
    }

    private boolean executeActualCheck(String serviceUrl, String secret, String backendUrl,
                                       PreviewAddressAnalyzer.PreviewAddressAssessment assessment) {
        OnlyOfficeConfigTestResult configTestResult = onlyOfficeConfigTestService.test(serviceUrl, secret);
        if (!configTestResult.isUrlReachable() || Boolean.FALSE.equals(configTestResult.getSecretValid())) {
            return true;
        }

        ReverseAccessResult probeResult = previewReverseAccessProbe.probeOnlyOffice(
                serviceUrl, secret, backendUrl);
        DiagnosticStatus status = previewAddressAnalyzer.resolveStatus(assessment, probeResult, true);
        return status == DiagnosticStatus.FAILED;
    }

    private String buildFingerprint(String serviceUrl, String secret, String backendUrl) {
        return DigestUtil.sha256Hex(String.valueOf(serviceUrl) + '\n'
                + String.valueOf(backendUrl) + '\n' + String.valueOf(secret));
    }

    private boolean isMixedContent(PreviewAddressAnalyzer.PreviewAddressAssessment assessment) {
        PreviewAddressAnalyzer.AddressInfo service = assessment.service();
        PreviewAddressAnalyzer.AddressInfo browser = assessment.browser();
        return service.valid()
                && browser.valid()
                && "http".equalsIgnoreCase(service.scheme())
                && "https".equalsIgnoreCase(browser.scheme());
    }

    private record CachedAvailability(String fingerprint, boolean blocked, long expiresAt) {

        private boolean matches(String expectedFingerprint, long now) {
            return fingerprint.equals(expectedFingerprint) && now < expiresAt;
        }

    }

}