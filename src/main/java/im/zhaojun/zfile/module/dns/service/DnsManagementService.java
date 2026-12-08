package im.zhaojun.zfile.module.dns.service;

import cn.hutool.core.util.StrUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.DnsLookupUtil;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.dns.enums.DnsModeEnum;
import im.zhaojun.zfile.module.dns.enums.DnsTestModeEnum;
import im.zhaojun.zfile.module.dns.request.DnsTestRequest;
import im.zhaojun.zfile.module.dns.request.UpdateDnsSettingRequest;
import im.zhaojun.zfile.module.dns.result.DnsCheckResult;
import im.zhaojun.zfile.module.dns.result.DnsResolveResult;
import im.zhaojun.zfile.module.dns.result.DnsStatusResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.net.InetAddress;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * DNS 管理服务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DnsManagementService {

    /**
     * 默认测试域名。
     */
    public static final String DEFAULT_TEST_DOMAIN = "www.baidu.com";

    private static final String UNCHECKED_STATUS = "unknown";

    private static final String UNCHECKED_MESSAGE = "尚未检测";

    private final SystemConfigService systemConfigService;

    private final DnsResolverClient dnsResolverClient;

    /**
     * 启动后执行一次 DNS 检测。
     */
    @Async
    @EventListener(ApplicationReadyEvent.class)
    public void checkDnsOnStartup() {
        try {
            SystemConfigDTO config = systemConfigService.getSystemConfig();
            DnsCheckResult checkResult = doCheck(resolveDnsMode(config.getDnsMode()), config.getCustomDnsServer(),
                    DEFAULT_TEST_DOMAIN, false);

            updateDnsCheckResult(new SystemConfigDTO(), checkResult);
            log.info("启动时 DNS 检测完成, dnsMode: {}, status: {}, message: {}",
                    checkResult.getDnsMode(), checkResult.getStatus(), checkResult.getMessage());
        } catch (Exception e) {
            log.error("启动 DNS 检测失败", e);
        }
    }

    public List<String> getSystemDnsServers() {
        List<String> systemDnsServers = dnsResolverClient.getSystemDnsServers();
        log.debug("读取系统 DNS 列表, count: {}", systemDnsServers.size());
        return systemDnsServers;
    }

    public DnsRuntimeConfig getRuntimeConfig() {
        SystemConfigDTO config = systemConfigService.getSystemConfig();
        return new DnsRuntimeConfig(resolveDnsMode(config.getDnsMode()), config.getCustomDnsServer());
    }

    public DnsStatusResult getDnsStatus() {
        return buildDnsStatus(systemConfigService.getSystemConfig());
    }

    /**
     * 保存 DNS 设置，并立即刷新最近一次检测结果（保存后仅检测当前启用模式）。
     *
     * @param   request
     *          DNS 设置请求
     *
     * @return  最新 DNS 状态
     *
     * @throws  BizException
     *          自定义模式下地址为空或格式错误时抛出 {@link ErrorCode#BIZ_BAD_REQUEST}；捐赠版授权校验按该地址解析授权服务器，
     *          保存无效地址会导致授权校验失败
     */
    public DnsStatusResult updateDnsSetting(UpdateDnsSettingRequest request) {
        DnsModeEnum dnsMode = request.getDnsMode();
        String customDnsServer = StrUtil.trimToEmpty(request.getCustomDnsServer());
        if (dnsMode == DnsModeEnum.CUSTOM) {
            requireValidCustomDnsServer(customDnsServer);
        }

        DnsCheckResult checkResult = doCheck(dnsMode, customDnsServer, DEFAULT_TEST_DOMAIN, false);

        SystemConfigDTO updateConfig = new SystemConfigDTO();
        updateConfig.setDnsMode(dnsMode);
        updateConfig.setCustomDnsServer(customDnsServer);
        updateDnsCheckResult(updateConfig, checkResult);

        log.info("管理员更新 DNS 设置成功, dnsMode: {}, customDnsServer: {}, status: {}, message: {}",
                updateConfig.getDnsMode(), updateConfig.getCustomDnsServer(),
                checkResult.getStatus(), checkResult.getMessage());
        return buildDnsStatus(systemConfigService.getSystemConfig());
    }

    /**
     * 在线测试系统和自定义 DNS。
     *
     * @param   request
     *          测试请求
     *
     * @return  测试结果
     */
    public DnsCheckResult testDns(DnsTestRequest request) {
        DnsTestModeEnum mode = request.getMode();
        String domain = StrUtil.trim(request.getDomain());
        String customDnsServer = StrUtil.trim(request.getCustomDnsServer());

        boolean includeBoth = mode == DnsTestModeEnum.BOTH;
        DnsModeEnum dnsMode = resolveTestDnsMode(mode);

        DnsCheckResult result = doCheck(dnsMode, customDnsServer, domain, includeBoth);
        log.info("管理员执行 DNS 在线测试, mode: {}, customDnsServer: {}, domain: {}, status: {}, message: {}",
                mode, customDnsServer, domain, result.getStatus(), result.getMessage());
        return result;
    }

    /**
     * 更新 DNS 登录提醒开关。
     *
     * @param   disabled
     *          是否关闭登录后 DNS 异常提醒
     *
     * @return  最新 DNS 状态
     */
    public DnsStatusResult updateLoginNotifyDisabled(boolean disabled) {
        SystemConfigDTO updateConfig = new SystemConfigDTO();
        updateConfig.setDnsLoginNotifyDisabled(disabled);
        systemConfigService.updateSystemConfig(updateConfig);

        log.info("管理员更新 DNS 登录提醒开关, disabled: {}", disabled);
        return buildDnsStatus(systemConfigService.getSystemConfig());
    }

    private DnsStatusResult buildDnsStatus(SystemConfigDTO config) {
        DnsStatusResult result = new DnsStatusResult();
        result.setDnsMode(resolveDnsMode(config.getDnsMode()));
        result.setCustomDnsServer(config.getCustomDnsServer());
        DnsCheckResult details = config.getDnsLastCheckDetails();
        result.setLastCheckDetails(details);
        if (details == null) {
            result.setLastCheckStatus(UNCHECKED_STATUS);
            result.setLastCheckMessage(UNCHECKED_MESSAGE);
        } else {
            result.setLastCheckTime(details.getCheckTime());
            result.setLastCheckStatus(details.getStatus());
            result.setLastCheckMessage(details.getMessage());
        }
        result.setLoginNotifyDisabled(Boolean.TRUE.equals(config.getDnsLoginNotifyDisabled()));
        return result;
    }

    private DnsCheckResult doCheck(DnsModeEnum dnsMode, String customDnsServer, String domain, boolean includeBoth) {
        DnsCheckResult result = new DnsCheckResult();
        DnsModeEnum effectiveDnsMode = includeBoth ? null : resolveDnsMode(dnsMode);
        List<String> systemDnsServers = getSystemDnsServers();
        result.setDnsMode(effectiveDnsMode);
        result.setDomain(domain);
        result.setCustomDnsServer(customDnsServer);
        result.setCheckTime(System.currentTimeMillis());

        boolean shouldCheckSystem = includeBoth || effectiveDnsMode == DnsModeEnum.SYSTEM;
        if (shouldCheckSystem) {
            result.setSystemResolve(resolveBySystemDns(domain));
        }

        boolean shouldCheckCustom = includeBoth || effectiveDnsMode == DnsModeEnum.CUSTOM;
        if (shouldCheckCustom && StrUtil.isNotBlank(customDnsServer)) {
            result.setCustomResolve(resolveByCustomDns(domain, customDnsServer));
        } else if (shouldCheckCustom) {
            result.setCustomResolve(buildFailedResolveResult("未配置自定义 DNS", 0L));
        }

        fillSummary(result, includeBoth, systemDnsServers);
        return result;
    }

    private void fillSummary(DnsCheckResult result, boolean includeBoth, List<String> systemDnsServers) {
        if (includeBoth) {
            boolean systemSuccess = result.getSystemResolve() != null && Boolean.TRUE.equals(result.getSystemResolve().getSuccess());
            boolean customSuccess = result.getCustomResolve() != null && Boolean.TRUE.equals(result.getCustomResolve().getSuccess());

            if (systemSuccess && customSuccess) {
                result.setStatus("success");
                result.setMessage("双路解析均成功");
                return;
            }
            if (systemSuccess) {
                result.setStatus("warn");
                result.setMessage("系统 DNS 解析成功，自定义 DNS 解析失败");
                return;
            }
            if (customSuccess) {
                result.setStatus("warn");
                result.setMessage("系统 DNS 解析失败，自定义 DNS 解析成功");
                return;
            }
            result.setStatus("fail");
            result.setMessage("系统 DNS 与自定义 DNS 均解析失败");
            return;
        }

        if (result.getDnsMode() == DnsModeEnum.CUSTOM) {
            if (StrUtil.isBlank(result.getCustomDnsServer())) {
                result.setStatus("fail");
                result.setMessage("当前为自定义 DNS 模式，但未配置自定义 DNS 地址");
                return;
            }
            if (result.getCustomResolve() == null || !Boolean.TRUE.equals(result.getCustomResolve().getSuccess())) {
                result.setStatus("fail");
                result.setMessage("自定义 DNS 解析失败");
                return;
            }
            result.setStatus("success");
            result.setMessage("自定义 DNS 工作正常");
            return;
        }

        if (systemDnsServers.isEmpty()) {
            result.setStatus("fail");
            result.setMessage("未读取到系统 DNS 配置");
            return;
        }

        if (result.getSystemResolve() == null || !Boolean.TRUE.equals(result.getSystemResolve().getSuccess())) {
            result.setStatus("fail");
            result.setMessage("系统 DNS 解析失败，建议配置自定义 DNS");
            return;
        }
        result.setStatus("success");
        result.setMessage("系统 DNS 工作正常");
    }

    private void requireValidCustomDnsServer(String customDnsServer) {
        if (customDnsServer.isEmpty()) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "自定义 DNS 地址不能为空");
        }
        try {
            DnsLookupUtil.parseDnsServerConfig(customDnsServer);
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "自定义 DNS 地址格式错误", e);
        }
    }

    private DnsModeEnum resolveTestDnsMode(DnsTestModeEnum mode) {
        return switch (mode) {
            case SYSTEM -> DnsModeEnum.SYSTEM;
            case CUSTOM -> DnsModeEnum.CUSTOM;
            default -> null;
        };
    }

    private DnsResolveResult resolveBySystemDns(String domain) {
        long startTime = System.currentTimeMillis();
        try {
            InetAddress[] inetAddresses = dnsResolverClient.resolveBySystemDns(domain);
            return buildSuccessResolveResult(Arrays.stream(inetAddresses)
                    .map(InetAddress::getHostAddress)
                    .distinct()
                    .collect(Collectors.toList()), System.currentTimeMillis() - startTime);
        } catch (Exception e) {
            return buildFailedResolveResult(e.getMessage(), System.currentTimeMillis() - startTime);
        }
    }

    private DnsResolveResult resolveByCustomDns(String domain, String dnsServer) {
        long startTime = System.currentTimeMillis();
        try {
            String[] ips = dnsResolverClient.resolveByCustomDns(domain, dnsServer);
            if (ips == null || ips.length == 0) {
                return buildFailedResolveResult("未解析到 IP", System.currentTimeMillis() - startTime);
            }
            return buildSuccessResolveResult(Arrays.asList(ips), System.currentTimeMillis() - startTime);
        } catch (Exception e) {
            return buildFailedResolveResult(e.getMessage(), System.currentTimeMillis() - startTime);
        }
    }

    private DnsModeEnum resolveDnsMode(DnsModeEnum dnsMode) {
        return dnsMode == null ? DnsModeEnum.SYSTEM : dnsMode;
    }

    private DnsResolveResult buildSuccessResolveResult(List<String> ips, long costMs) {
        DnsResolveResult result = new DnsResolveResult();
        result.setSuccess(true);
        result.setIps(ips);
        result.setCostMs(costMs);
        return result;
    }

    private DnsResolveResult buildFailedResolveResult(String error, long costMs) {
        DnsResolveResult result = new DnsResolveResult();
        result.setSuccess(false);
        result.setIps(Collections.emptyList());
        result.setCostMs(costMs);
        result.setError(error);
        return result;
    }

    private void updateDnsCheckResult(SystemConfigDTO updateConfig, DnsCheckResult checkResult) {
        updateConfig.setDnsLastCheckDetails(checkResult);
        systemConfigService.updateSystemConfig(updateConfig);
    }

    /**
     * 运行时 DNS 配置。
     */
    public record DnsRuntimeConfig(DnsModeEnum dnsMode, String customDnsServer) {
    }

}