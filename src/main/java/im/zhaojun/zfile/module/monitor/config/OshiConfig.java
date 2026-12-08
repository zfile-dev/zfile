package im.zhaojun.zfile.module.monitor.config;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;
import oshi.util.GlobalConfig;

/**
 * OSHI 系统信息库配置类。
 *
 * @author zhaojun
 */
@Slf4j
@Configuration
public class OshiConfig {

    @PostConstruct
    public void init() {
        // Windows 进程状态查询等待时间（秒），设为 0 避免获取进程信息时的延迟
        GlobalConfig.set("oshi.os.windows.procstate.waitsec", 0);
        // Windows WMI 查询超时时间（毫秒）
        GlobalConfig.set("oshi.os.windows.wmi.timeout", 5000);
        if (log.isDebugEnabled()) {
            log.debug("OSHI 配置初始化完成");
        }
    }

}