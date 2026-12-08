package im.zhaojun.zfile.core.config.spring;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletRequestWrapper;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.ServletResponseWrapper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.web.server.autoconfigure.ServerProperties;
import org.springframework.boot.web.server.Compression;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourceRegion;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpOutputMessage;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.ResourceHttpMessageConverter;
import org.springframework.http.converter.ResourceRegionHttpMessageConverter;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * 本地文件响应交给 Tomcat 以 sendfile 发送：文件内容由内核直接写入 socket，应用不再逐块读取复制；
 * 响应头提交后请求线程即返回，剩余数据由 Tomcat 的 poller 线程非阻塞发送，慢速客户端不再占用请求线程.
 *
 * <p>以下情况仍由 Spring 复制内容：异步请求，Tomcat 的异步完成路径不执行 sendfile 发送；非 GET 请求，
 * Tomcat 对 HEAD 请求也会在响应头之后发送文件；连接器不支持 sendfile，
 * 如启用了 HTTPS；响应被 Tomcat 以外的包装类包装，包装类可能需要处理响应内容；文件或区段小于 {@link #MIN_SENDFILE_SIZE}；
 * 响应类型属于已开启的响应压缩类型，Tomcat 不压缩 sendfile 响应。限速下载的响应体不是 {@link FileSystemResource}，不受影响。
 *
 * @author zhaojun
 */
@Configuration
public class TomcatSendfileConfig implements WebMvcConfigurer {

    /**
     * 与 Tomcat DefaultServlet 的 sendfileSize 默认值一致，更小的内容直接复制不比 sendfile 慢.
     */
    static final long MIN_SENDFILE_SIZE = 48 * 1024;

    private static final String SENDFILE_SUPPORT = "org.apache.tomcat.sendfile.support";

    private static final String SENDFILE_FILENAME = "org.apache.tomcat.sendfile.filename";

    private static final String SENDFILE_START = "org.apache.tomcat.sendfile.start";

    private static final String SENDFILE_END = "org.apache.tomcat.sendfile.end";

    private static final String TOMCAT_PACKAGE_PREFIX = "org.apache.catalina.";

    private static final String TOMCAT_RESPONSE_FACADE = "org.apache.catalina.connector.ResponseFacade";

    private static final String SPRING_LIFECYCLE_RESPONSE =
            "org.springframework.web.context.request.async.StandardServletAsyncWebRequest$LifecycleHttpServletResponse";

    private final ObjectProvider<ServerProperties> serverProperties;

    public TomcatSendfileConfig(ObjectProvider<ServerProperties> serverProperties) {
        this.serverProperties = serverProperties;
    }

    @Override
    public void extendMessageConverters(List<HttpMessageConverter<?>> converters) {
        converters.replaceAll(converter -> {
            if (converter.getClass() == ResourceHttpMessageConverter.class) {
                return new SendfileResourceHttpMessageConverter();
            }
            if (converter.getClass() == ResourceRegionHttpMessageConverter.class) {
                return new SendfileResourceRegionHttpMessageConverter();
            }
            return converter;
        });
    }

    /**
     * 满足 sendfile 条件时设置 Tomcat 的 sendfile 请求属性，调用方随后不得再写出响应内容.
     *
     * @param   file
     *          要发送的文件
     * @param   start
     *          起始字节位置
     * @param   end
     *          结束字节位置（不含）
     * @param   outputMessage
     *          HTTP 响应
     * @return  已交给 Tomcat 发送时返回 true
     */
    private boolean trySendfile(FileSystemResource file, long start, long end, HttpOutputMessage outputMessage) throws IOException {
        if (end - start < MIN_SENDFILE_SIZE
                || !(outputMessage instanceof ServletServerHttpResponse servletResponse)
                || !isTomcatResponse(servletResponse.getServletResponse())
                || isCompressible(outputMessage.getHeaders().getContentType())) {
            return false;
        }
        RequestAttributes requestAttributes = RequestContextHolder.getRequestAttributes();
        if (!(requestAttributes instanceof ServletRequestAttributes servletRequestAttributes)) {
            return false;
        }
        HttpServletRequest request = servletRequestAttributes.getRequest();
        // 属性设置在容器原始请求上才会传给 Tomcat 连接器，内部转发等包装请求不一定转交。
        ServletRequest containerRequest = request;
        while (containerRequest instanceof ServletRequestWrapper wrapper) {
            containerRequest = wrapper.getRequest();
        }
        if (request.isAsyncStarted() || request.getDispatcherType() == DispatcherType.ASYNC
                || !HttpMethod.GET.matches(request.getMethod())
                || !Boolean.TRUE.equals(containerRequest.getAttribute(SENDFILE_SUPPORT))) {
            return false;
        }
        containerRequest.setAttribute(SENDFILE_FILENAME, file.getFile().getCanonicalPath());
        containerRequest.setAttribute(SENDFILE_START, start);
        containerRequest.setAttribute(SENDFILE_END, end);
        return true;
    }

    /**
     * 响应只被 Tomcat 的内部转发包装或 Spring MVC 为每个请求添加的生命周期包装（只在出错后拦截写出）包装时，
     * 写出的内容原样到达连接器，可以绕过它们直接发送.
     */
    private boolean isTomcatResponse(ServletResponse response) {
        ServletResponse current = response;
        while (current instanceof ServletResponseWrapper wrapper) {
            String wrapperClass = current.getClass().getName();
            if (!wrapperClass.startsWith(TOMCAT_PACKAGE_PREFIX) && !SPRING_LIFECYCLE_RESPONSE.equals(wrapperClass)) {
                return false;
            }
            current = wrapper.getResponse();
        }
        return TOMCAT_RESPONSE_FACADE.equals(current.getClass().getName());
    }

    private boolean isCompressible(MediaType contentType) {
        ServerProperties properties = serverProperties.getIfAvailable();
        if (contentType == null || properties == null) {
            return false;
        }
        Compression compression = properties.getCompression();
        return compression.getEnabled() && Arrays.stream(compression.getMimeTypes())
                .anyMatch(mimeType -> MediaType.parseMediaType(mimeType).includes(contentType));
    }

    private class SendfileResourceHttpMessageConverter extends ResourceHttpMessageConverter {

        @Override
        protected void writeContent(Resource resource, HttpOutputMessage outputMessage) throws IOException {
            if (!(resource instanceof FileSystemResource file) || !trySendfile(file, 0, file.contentLength(), outputMessage)) {
                super.writeContent(resource, outputMessage);
            }
        }

    }

    private class SendfileResourceRegionHttpMessageConverter extends ResourceRegionHttpMessageConverter {

        @Override
        protected void writeResourceRegion(ResourceRegion region, HttpOutputMessage outputMessage) throws IOException {
            if (region.getResource() instanceof FileSystemResource file) {
                long length = file.contentLength();
                long start = region.getPosition();
                long end = Math.min(start + region.getCount(), length);
                if (trySendfile(file, start, end, outputMessage)) {
                    // 与 Spring 写出单个区段时设置的响应头一致。
                    outputMessage.getHeaders().set(HttpHeaders.CONTENT_RANGE, "bytes " + start + '-' + (end - 1) + '/' + length);
                    outputMessage.getHeaders().setContentLength(end - start);
                    return;
                }
            }
            super.writeResourceRegion(region, outputMessage);
        }

    }

}