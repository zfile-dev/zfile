package im.zhaojun.zfile.core.config.spring;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.servlet.ServletWebServerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.format.FormatterRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.time.Duration;

/**
 * ZFile Web 相关配置.
 *
 * @author zhaojun
 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    /**
     * 支持 url 中传入 <>[\]^`{|} 这些特殊字符，并限制读取请求体时等待数据的时长.
     *
     * @param   uploadReadTimeout
     *          读取请求体时连续收不到数据的最长等待时间
     * @return  Tomcat Web 服务工厂
     */
    @Bean
    public ServletWebServerFactory webServerFactory(@Value("${zfile.upload-read-timeout:20s}") Duration uploadReadTimeout) {
        if (uploadReadTimeout.isNegative() || uploadReadTimeout.isZero()) {
            throw new IllegalArgumentException("zfile.upload-read-timeout 必须大于 0，当前值: " + uploadReadTimeout);
        }
        TomcatServletWebServerFactory webServerFactory = new TomcatServletWebServerFactory();

        webServerFactory.addConnectorCustomizers(connector -> {
            // 动态文件路径和查询参数允许业务文件名中的特殊字符。
            connector.setProperty("relaxedPathChars", "<>[\\]^`{|}");
            connector.setProperty("relaxedQueryChars", "<>[\\]^`{|}");
            // 网络中断而连接未关闭时，tus PATCH 请求阻塞在读取请求体上并持有上传锁，tus 无法打断阻塞中的读取。
            // 读超时默认等于 60 秒的连接超时，期间客户端续传的 HEAD 请求等待 5 秒后都会收到 423，重试很快用尽。
            connector.setProperty("disableUploadTimeout", "false");
            connector.setProperty("connectionUploadTimeout", String.valueOf(uploadReadTimeout.toMillis()));
        });
        return webServerFactory;
    }

    /**
     * 添加自定义枚举格式化器, 支持请求参数字符串到标记 @EnumValue 字段的枚举
     * (如存储类型枚举 {@code StorageTypeEnum}) 的转换.
     */
    @Override
    public void addFormatters(FormatterRegistry registry) {
        registry.addConverterFactory(new StringToEnumConverterFactory());
    }

}