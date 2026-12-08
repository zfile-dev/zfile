package im.zhaojun.zfile.module.telemetry.config;

import im.zhaojun.zfile.core.util.StringUtils;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 匿名使用统计配置。
 *
 * @author zhaojun
 */
@Data
@Component
@ConfigurationProperties(prefix = "zfile.telemetry")
public class TelemetryProperties {

    private boolean enabled = true;

    private String endpoint = "https://www.zfile.vip/api/telemetry/report";

    /**
     * 是否执行上报，上报地址为空时视为关闭。
     *
     * @return  是否执行上报
     */
    public boolean isReportEnabled() {
        return enabled && StringUtils.isNotBlank(endpoint);
    }

}