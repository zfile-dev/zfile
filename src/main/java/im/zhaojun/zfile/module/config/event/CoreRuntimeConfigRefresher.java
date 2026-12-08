package im.zhaojun.zfile.module.config.event;

import im.zhaojun.zfile.core.filter.SecurityFilter;
import im.zhaojun.zfile.core.util.ClientIpUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 应用就绪或系统配置变更时，更新安全黑名单和客户端 IP 识别配置。
 * 首次更新前黑名单不拦截请求，客户端 IP 仅取 TCP 对端地址。
 *
 * @author zhaojun
 */
@Component
@RequiredArgsConstructor
public class CoreRuntimeConfigRefresher {

    private final SystemConfigService systemConfigService;

    private final SecurityFilter securityFilter;

    @EventListener(ApplicationReadyEvent.class)
    public void init() {
        refresh(systemConfigService.getSystemConfig());
    }

    @EventListener(SystemConfigChangedEvent.class)
    public void onConfigChanged(SystemConfigChangedEvent event) {
        refresh(event.getSystemConfigDTO());
    }

    private void refresh(SystemConfigDTO config) {
        securityFilter.updateBlocklists(
                StringUtils.splitLines(config.getAccessIpBlocklist()),
                StringUtils.splitLines(config.getAccessUaBlocklist()));
        ClientIpUtils.updateConfig(
                ClientIpUtils.normalizeConfiguredHeaders(config.getCustomClientIpHeaders()),
                config.getTrustedProxyCidrs());
    }

}