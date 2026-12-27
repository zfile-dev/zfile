package im.zhaojun.zfile.module.storage.support.webdav;

import com.github.sardine.impl.SardineImpl;
import org.apache.http.HttpHeaders;
import org.apache.http.client.ResponseHandler;
import org.apache.http.client.config.RequestConfig;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpRequestBase;
import org.apache.http.client.protocol.HttpClientContext;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

/**
 * 自定义 Sardine 实现，支持设置连接超时和读取超时时间。
 * 使用 UTF-8 编码生成 Basic Auth header，修复 Sardine 默认 ISO-8859-1 编码导致中文用户名/密码认证失败的问题。
 */
public class CustomSardine extends SardineImpl {

    private final Duration connectTimeout;

    private final Duration readTimeout;

    private final String authHeader;

    public CustomSardine(String username, String password, Duration connectTimeout, Duration readTimeout) {
        super();
        this.connectTimeout = connectTimeout;
        this.readTimeout = readTimeout;
        // 手动构建 UTF-8 编码的 Authorization header，绕过 Sardine 默认的 ISO-8859-1 编码
        if (username != null && password != null) {
            String credentials = username + ":" + password;
            this.authHeader = "Basic " + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
        } else {
            this.authHeader = null;
        }
    }

    /**
     * 发送带 Range 请求头的 GET 请求，返回未校验状态码的原始响应。
     *
     * <p>{@link #get(String, java.util.Map)} 只返回响应体，无法区分服务端按区间返回的 206 和忽略 Range 返回完整文件的 200，
     * 因此由调用方根据状态码和 Content-Range 判断，并负责关闭响应。</p>
     *
     * @param   url
     *          文件地址
     * @param   range
     *          Range 请求头的值
     * @return  原始响应
     * @throws  IOException
     *          请求失败
     */
    public CloseableHttpResponse getRange(String url, String range) throws IOException {
        HttpGet get = new HttpGet(url);
        get.setHeader(HttpHeaders.RANGE, range);
        get.setHeader(HttpHeaders.ACCEPT_ENCODING, "identity");
        return (CloseableHttpResponse) execute(get);
    }

    @Override
    protected <T> T execute(HttpClientContext context, HttpRequestBase request, ResponseHandler<T> responseHandler) throws IOException {
        RequestConfig.Builder configBuilder = request.getConfig() != null ? RequestConfig.copy(request.getConfig()) : RequestConfig.custom();

        if (connectTimeout != null && connectTimeout.compareTo(Duration.ZERO) > 0) {
            configBuilder.setConnectTimeout((int) (1000 * connectTimeout.getSeconds() + connectTimeout.getNano() / 1000000));
            configBuilder.setConnectionRequestTimeout((int) (1000 * connectTimeout.getSeconds() + connectTimeout.getNano() / 1000000));
        }
        if (readTimeout != null && readTimeout.compareTo(Duration.ZERO) > 0) {
            configBuilder.setSocketTimeout((int) (1000 * readTimeout.getSeconds() + readTimeout.getNano() / 1000000));
        }

        request.setConfig(configBuilder.build());

        if (authHeader != null) {
            request.setHeader("Authorization", authHeader);
        }

        return super.execute(context, request, responseHandler);
    }

}