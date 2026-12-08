package im.zhaojun.zfile.core.config.spring;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * 时间相关 Bean 配置。
 *
 * @author zhaojun
 */
@Configuration
public class TimeConfig {

    /**
     * 系统默认时钟。
     *
     * @return  系统默认时钟
     */
    @Bean
    public Clock systemClock() {
        return Clock.systemDefaultZone();
    }

}