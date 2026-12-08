package im.zhaojun.zfile.module.update.client;

import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.update.model.UpdateMetadata;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.time.Duration;

/**
 * 更新元数据 HTTP 客户端.
 *
 * @author zhaojun
 */
@Component
public class UpdateMetadataClient {

    private static final int MAX_RESPONSE_CHARS = 256 * 1024;

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

    private static final Duration READ_TIMEOUT = Duration.ofSeconds(10);

    /**
     * 从文档站读取更新元数据.
     *
     * @param   metadataUri
     *          更新元数据地址
     * @return  更新元数据
     */
    public UpdateMetadata fetch(URI metadataUri) {
        String body = RestClientSupport.createHandle(builder -> builder
                        .connectTimeout(CONNECT_TIMEOUT)
                        .readTimeout(READ_TIMEOUT))
                .getRestClient()
                .get()
                .uri(metadataUri)
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(String.class);
        if (body == null || body.isBlank()) {
            throw new IllegalStateException("更新元数据响应为空");
        }
        if (body.length() > MAX_RESPONSE_CHARS) {
            throw new IllegalStateException("更新元数据响应超过 256 KiB 限制");
        }
        return JsonUtil.parseObjectRequired(body, UpdateMetadata.class);
    }

}