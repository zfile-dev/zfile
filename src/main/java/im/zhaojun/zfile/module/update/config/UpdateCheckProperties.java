package im.zhaojun.zfile.module.update.config;

import im.zhaojun.zfile.core.util.UrlUtils;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.net.URI;

/**
 * 更新检测配置.
 *
 * @author zhaojun
 */
@Data
@Slf4j
@Component
@ConfigurationProperties(prefix = "zfile.update")
public class UpdateCheckProperties {

    private static final String DEFAULT_METADATA_URL = "https://docs.zfile.vip/update/latest.json";

    private String metadataUrl = DEFAULT_METADATA_URL;

    /**
     * 获取更新元数据地址，无效配置使用默认地址。
     *
     * @return  更新元数据地址
     */
    public URI getMetadataUri() {
        String value = metadataUrl;
        URI uri = UrlUtils.parseHttpUri(value == null ? null : value.trim());
        if (uri != null) {
            return uri;
        }
        String fallback = DEFAULT_METADATA_URL;
        log.warn("更新元数据地址配置无效，回退默认地址: configured={}, fallback={}", value, fallback);
        return URI.create(fallback);
    }

}