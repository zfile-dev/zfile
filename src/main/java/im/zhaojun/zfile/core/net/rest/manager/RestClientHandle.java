package im.zhaojun.zfile.core.net.rest.manager;

import im.zhaojun.zfile.core.net.rest.config.RestClientProfile;
import im.zhaojun.zfile.core.net.rest.enums.HttpLogLevel;
import lombok.Getter;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.function.Function;

/**
 * RestClient 句柄，包含实例与配置。
 * 支持普通请求和流式下载两种模式。
 */
@Getter
public class RestClientHandle {

    private final RestClient restClient;

    private final RestClientProfile profile;

    /**
     * 流式 RestClient 创建工厂，用于懒加载创建流式 RestClient。
     */
    private final Function<RestClientProfile, RestClient> streamingFactory;

    /**
     * 流式下载专用 RestClient，懒加载创建。
     */
    private volatile RestClient streamingRestClient;

    public RestClientHandle(RestClient restClient, RestClientProfile profile,
                            Function<RestClientProfile, RestClient> streamingFactory) {
        this.restClient = restClient;
        this.profile = profile;
        this.streamingFactory = streamingFactory;
    }

    /**
     * 获取流式传输客户端：禁用响应缓存和请求日志，读取不设超时。
     */
    public RestClient getStreamingRestClient() {
        if (streamingRestClient == null) {
            synchronized (this) {
                if (streamingRestClient == null) {
                    RestClientProfile streamingProfile = profile.toBuilder()
                            .disableBuffering(true)
                            .maxLogLevel(HttpLogLevel.NONE)
                            .readTimeout(Duration.ZERO)
                            .build();
                    streamingRestClient = streamingFactory.apply(streamingProfile);
                }
            }
        }
        return streamingRestClient;
    }

}