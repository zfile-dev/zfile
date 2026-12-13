package im.zhaojun.zfile.core.util;

import cn.hutool.extra.servlet.JakartaServletUtil;
import cn.hutool.extra.spring.SpringUtil;
import im.zhaojun.zfile.core.constant.ZFileHttpHeaderConstant;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.net.rest.throttle.TransferRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.IOUtils;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRange;
import org.springframework.util.StreamUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 获取 Request 工具类
 *
 * @author zhaojun
 */
@Slf4j
public class RequestHolder {

    public static final String DOWNLOAD_ATTACHMENT_ATTRIBUTE = RequestHolder.class.getName() + ".downloadAttachment";

    public static boolean isDownloadRequested(HttpServletRequest request) {
        String[] values = request.getParameterValues("download");
        if (values == null) {
            return false;
        }
        if (values.length != 1 || (!"true".equals(values[0]) && !"false".equals(values[0]))) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "download 参数必须为 true 或 false，且只能传入一次");
        }
        return "true".equals(values[0]);
    }

    public static boolean isDownloadAttachmentRequested() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
                && Boolean.TRUE.equals(attributes.getRequest().getAttribute(DOWNLOAD_ATTACHMENT_ATTRIBUTE));
    }

    /**
     * 获取 HttpServletRequest
     *
     * @return HttpServletRequest
     */
    public static HttpServletRequest getRequest() {
        return ((ServletRequestAttributes) Objects.requireNonNull(RequestContextHolder.getRequestAttributes())).getRequest();
    }


    /**
     * 获取 HttpServletResponse
     *
     * @return HttpServletResponse
     */
    public static HttpServletResponse getResponse() {
        return ((ServletRequestAttributes) Objects.requireNonNull(RequestContextHolder.getRequestAttributes())).getResponse();
    }


    /**
     * 向 response 写入文件流.
     *
     * @param   inputStream
     *          文件输入流
     *
     * @param   fileName
     *          文件名称
     *
     * @param   fileSize
     *          文件大小，为 null 时不处理 Range，返回完整内容
     *
     * @param   limitSpeedKB
     *          限速 kb/s
     *
     * @param   isPartialContentFromInputStream
     *          表示输入流是否为部分内容。
     *          当该变量为 true 时，表示输入流已经根据 range 规则从存储源获取部分内容。
     *          在这种情况下，不需要跳过 range start 部分，可以直接从输入流的全部内容复制到输出流。
     *
     * @param   forceDownload
     *          是否强制下载
     */
    public static void writeFile(InputStream inputStream, String fileName, Long fileSize, Integer limitSpeedKB, boolean isPartialContentFromInputStream, boolean forceDownload) {
        if (inputStream == null) {
            throw new BizException(ErrorCode.BIZ_FILE_NOT_EXIST);
        }
        OutputStream outputStream = null;
        try (InputStream innerInputStream = inputStream) {
            HttpServletResponse response = RequestHolder.getResponse();

            DownloadPresentationResolver.DownloadPresentation presentation = SpringUtil.getBean(DownloadPresentationResolver.class)
                    .resolveDownloadPresentation(fileName, forceDownload);
            ContentDisposition contentDisposition = ContentDisposition
                    .builder(presentation.attachment() ? "attachment" : "inline")
                    .filename(fileName, StandardCharsets.UTF_8)
                    .build();
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION, contentDisposition.toString());
            response.setContentType(presentation.contentType().toString());
            if (presentation.contentSecurityPolicy() != null) {
                response.setHeader("Content-Security-Policy", presentation.contentSecurityPolicy());
            }
            if (presentation.noSniff()) {
                response.setHeader("X-Content-Type-Options", "nosniff");
            }

            TransferRateLimiter rateLimiter = SpringUtil.getBean(TransferRateLimiter.class);
            Integer effectiveLimitSpeed = rateLimiter.resolveLimit(() -> limitSpeedKB);
            outputStream = effectiveLimitSpeed == null
                    ? response.getOutputStream()
                    : rateLimiter.limit(response.getOutputStream(), effectiveLimitSpeed);

            if (fileSize != null && fileSize > 0) {
                String range = RequestHolder.getRequest().getHeader(HttpHeaders.RANGE);
                List<HttpRange> httpRanges = HttpRange.parseRanges(range);
                if (httpRanges.isEmpty()) {
                    httpRanges = Collections.singletonList(HttpRange.createByteRange(0, fileSize - 1));
                } else {
                    response.setStatus(HttpServletResponse.SC_PARTIAL_CONTENT);
                }
                HttpRange httpRange = CollectionUtils.getFirst(httpRanges);
                long startPos = httpRange.getRangeStart(fileSize);
                long endPos = httpRange.getRangeEnd(fileSize);
                if (response.getStatus() == HttpServletResponse.SC_PARTIAL_CONTENT) {
                    response.setHeader(HttpHeaders.CONTENT_RANGE, "bytes " + startPos + "-" + endPos + StringUtils.SLASH + fileSize);
                }

                response.setHeader(HttpHeaders.ACCEPT_RANGES, "bytes");
                response.setContentLengthLong(endPos - startPos + 1);
                if (isPartialContentFromInputStream) {
                    StreamUtils.copy(innerInputStream, outputStream);
                } else {
                    StreamUtils.copyRange(innerInputStream, outputStream, startPos, endPos);
                }
                return;
            }

            StreamUtils.copy(innerInputStream, outputStream);
        } catch (IOException e) {
            if (isIgnorableClientDisconnect(e)) {
                if (log.isDebugEnabled()) {
                    log.debug("skip IOException: {}", e.getMessage());
                }
            } else {
                throw new SystemException(e);
            }
        } finally {
            IOUtils.closeQuietly(outputStream);
        }
    }

    /**
     * 判断写出文件流时的 IOException 是否由客户端断开连接引起。
     *
     * @param   e
     *          写出文件流时捕获的 IOException
     *
     * @return  true 表示客户端断开可忽略, false 表示需向上抛出
     */
    static boolean isIgnorableClientDisconnect(IOException e) {
        String message = e.getMessage();
        if (message == null) {
            return false;
        }
        return message.contains("Broken pipe") || message.contains("Connection reset by peer");
    }

    public static boolean isAxiosRequest() {
        HttpServletRequest request = RequestHolder.getRequest();
        String axiosRequest = JakartaServletUtil.getHeaderIgnoreCase(request, ZFileHttpHeaderConstant.AXIOS_REQUEST);
        return StringUtils.isNotEmpty(axiosRequest);
    }


    /**
     * 获取请求头中的 Axios-From 字段
     *
     * @return Axios-From 字段
     */
    public static String getAxiosFrom() {
        if (RequestContextHolder.getRequestAttributes() == null) {
            return null;
        }
        HttpServletRequest request = RequestHolder.getRequest();
        return JakartaServletUtil.getHeaderIgnoreCase(request, ZFileHttpHeaderConstant.AXIOS_FROM);
    }

    /**
     * 获取后端服务地址，如果经过了反向代理，需反向代理正确配置
     */
    public static String getRequestServerAddress() {
        if (RequestContextHolder.getRequestAttributes() == null) {
            return null;
        }
        return getRequestServerAddress(getRequest());
    }

    public static String getRequestServerAddress(HttpServletRequest request) {
        String forwardedHost = JakartaServletUtil.getHeaderIgnoreCase(request, "X-Forwarded-Host");
        String forwardedPort = JakartaServletUtil.getHeaderIgnoreCase(request, "X-Forwarded-Port");
        String forwardedProto = JakartaServletUtil.getHeaderIgnoreCase(request, "X-Forwarded-Proto");

        String scheme = StringUtils.isBlank(forwardedProto) ? request.getScheme() : forwardedProto;

        String hostHeader = StringUtils.isNotBlank(forwardedHost) ? forwardedHost : request.getHeader("Host");
        try {
            String host = request.getServerName();
            int port = -1;
            if (StringUtils.isNotBlank(hostHeader)) {
                URI authority = new URI("//" + hostHeader).parseServerAuthority();
                if (authority.getHost() == null || authority.getRawUserInfo() != null || !authority.getRawPath().isEmpty()
                        || authority.getRawQuery() != null || authority.getRawFragment() != null) {
                    return null;
                }
                host = authority.getHost();
                port = authority.getPort();
            }
            if (StringUtils.isNotBlank(forwardedPort)) {
                port = Integer.parseInt(forwardedPort);
                if (port < 0) {
                    return null;
                }
            } else if (port < 0 && StringUtils.isBlank(forwardedProto)) {
                port = request.getServerPort();
            }
            if (port > 65535) {
                return null;
            }
            if ((port == 443 && "https".equalsIgnoreCase(scheme)) || (port == 80 && "http".equalsIgnoreCase(scheme))) {
                port = -1;
            }
            return new URI(scheme, null, host, port, null, null, null).toString();
        } catch (NumberFormatException | URISyntaxException e) {
            return null;
        }
    }

    /**
     * 按 X-Forwarded-Host、Host、request.getServerName() 的优先级获取主机名。
     * 去除端口和 IPv6 方括号；代理头含多个主机时取第一个。
     *
     * @return  请求主机名；若无请求上下文则返回 null
     */
    public static String getRequestHostName() {
        if (RequestContextHolder.getRequestAttributes() == null) {
            return null;
        }
        HttpServletRequest request = RequestHolder.getRequest();

        String forwardedHost = JakartaServletUtil.getHeaderIgnoreCase(request, "X-Forwarded-Host");
        String hostHeader = StringUtils.isNotBlank(forwardedHost) ? forwardedHost : request.getHeader("Host");

        if (StringUtils.isBlank(hostHeader)) {
            return request.getServerName();
        }

        // 链式代理时 X-Forwarded-Host 可能为逗号分隔的多值，取第一个
        int commaIdx = hostHeader.indexOf(',');
        if (commaIdx >= 0) {
            hostHeader = hostHeader.substring(0, commaIdx).trim();
        }

        // IPv6 字面量：[::1]:8080 -> ::1
        if (hostHeader.startsWith("[")) {
            int closeIdx = hostHeader.indexOf(']');
            return closeIdx > 0 ? hostHeader.substring(1, closeIdx) : null;
        }

        // 普通 host[:port]
        int colonIdx = hostHeader.indexOf(':');
        return colonIdx >= 0 ? hostHeader.substring(0, colonIdx) : hostHeader;
    }


    /**
     * 获取当前请求的 Origin 请求头
     *
     * @return  Origin 请求头值
     */
    public static String getOriginAddress() {
        if (RequestContextHolder.getRequestAttributes() == null) {
            return null;
        }
        HttpServletRequest request = RequestHolder.getRequest();
        return JakartaServletUtil.getHeaderIgnoreCase(request, HttpHeaders.ORIGIN);
    }


}