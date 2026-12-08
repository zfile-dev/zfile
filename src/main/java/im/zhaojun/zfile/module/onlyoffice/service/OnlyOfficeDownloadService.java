package im.zhaojun.zfile.module.onlyoffice.service;

import cn.hutool.core.util.StrUtil;
import im.zhaojun.zfile.core.util.UrlUtils;
import im.zhaojun.zfile.module.storage.service.FileOperationOrchestrator;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLConnection;
import java.util.Locale;

/**
 * OnlyOffice 回调文件下载服务。
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class OnlyOfficeDownloadService {

    private static final int CONNECT_TIMEOUT_MILLIS = 5_000;

    private static final int READ_TIMEOUT_MILLIS = 30_000;

    private static final int MAX_REDIRECTS = 5;

    private final FileOperationOrchestrator fileOperationOrchestrator;

    public OnlyOfficeDownloadService(FileOperationOrchestrator fileOperationOrchestrator) {
        this.fileOperationOrchestrator = fileOperationOrchestrator;
    }

    /**
     * 下载 Document Server 保存的新内容并覆盖原文件。
     *
     * @param   callbackUrl
     *          回调中的新内容下载地址
     * @param   onlyOfficeUrl
     *          配置的 Document Server 地址
     * @param   fileService
     *          被编辑文件所在的代理流式存储源服务
     * @param   originalPath
     *          原文件路径（不含 rootPath）
     * @return  响应声明的内容长度（字节），未声明时为负数
     * @throws  IOException
     *          地址不匹配、重定向异常或网络错误
     * @throws  URISyntaxException
     *          地址非法
     * @throws  Exception
     *          写入存储源失败
     */
    public long downloadAndOverwrite(String callbackUrl, String onlyOfficeUrl,
                                     AbstractProxyTransferService<?> fileService, String originalPath) throws Exception {
        URLConnection connection = openDownloadConnection(callbackUrl, onlyOfficeUrl);
        long contentLength = connection.getContentLengthLong();
        try (InputStream inputStream = connection.getInputStream()) {
            fileOperationOrchestrator.uploadFile(fileService, originalPath, inputStream, contentLength);
        }
        return contentLength;
    }

    /**
     * 打开 OnlyOffice 回调下载连接，每次重定向均校验与配置的 Document Server 同源。
     *
     * @param   callbackUrl
     *          回调下载地址（新内容 url 或 changesurl）
     * @param   onlyOfficeUrl
     *          配置的 Document Server 地址
     * @return  已建立、可读取内容的连接
     * @throws  IOException
     *          地址不匹配、重定向异常或网络错误
     * @throws  URISyntaxException
     *          地址非法
     */
    public URLConnection openDownloadConnection(String callbackUrl, String onlyOfficeUrl) throws IOException, URISyntaxException {
        URI currentUri = parseHttpUri(callbackUrl);
        URI onlyOfficeUri = parseHttpUri(onlyOfficeUrl);

        for (int i = 0; i <= MAX_REDIRECTS; i++) {
            validateSameOrigin(currentUri, onlyOfficeUri);
            URLConnection connection = currentUri.toURL().openConnection();
            connection.setConnectTimeout(CONNECT_TIMEOUT_MILLIS);
            connection.setReadTimeout(READ_TIMEOUT_MILLIS);

            if (connection instanceof HttpURLConnection httpConnection) {
                httpConnection.setInstanceFollowRedirects(false);
                int responseCode = httpConnection.getResponseCode();
                if (isRedirect(responseCode)) {
                    String location = httpConnection.getHeaderField("Location");
                    httpConnection.disconnect();
                    if (StrUtil.isBlank(location)) {
                        throw new IOException("OnlyOffice 下载地址重定向缺少 Location");
                    }
                    currentUri = currentUri.resolve(location);
                    continue;
                }
            }
            return connection;
        }
        throw new IOException("OnlyOffice 下载地址重定向次数超过限制");
    }

    /**
     * 解析回调地址的 host，用于脱敏日志（只输出 host，不输出完整直链）.
     *
     * @param   rawUrl
     *          原始地址
     * @return  host，解析失败返回空串
     */
    public String safeHost(String rawUrl) {
        return UrlUtils.safeHost(rawUrl, "");
    }

    /**
     * 解析 OnlyOffice 地址，非 http/https 绝对地址（含空值、格式错误、缺少 host）按地址非法拒绝。
     * 路径中的 {@code .}、{@code ..} 段先规范化，避免相对段原样发往 Document Server。
     */
    private URI parseHttpUri(String rawUrl) throws URISyntaxException {
        URI uri = UrlUtils.parseHttpUri(rawUrl);
        if (uri == null) {
            throw new URISyntaxException(StrUtil.nullToEmpty(rawUrl), "OnlyOffice URL 须为带 host 的 http/https 地址");
        }
        return uri.normalize();
    }

    private void validateSameOrigin(URI callbackUri, URI onlyOfficeUri) throws IOException {
        if (!normalizeScheme(callbackUri).equals(normalizeScheme(onlyOfficeUri))
                || !normalizeHost(callbackUri).equals(normalizeHost(onlyOfficeUri))
                || normalizePort(callbackUri) != normalizePort(onlyOfficeUri)) {
            throw new IOException("OnlyOffice 下载地址与配置的 Document Server 不匹配");
        }
    }

    private String normalizeScheme(URI uri) {
        return uri.getScheme().toLowerCase(Locale.ROOT);
    }

    private String normalizeHost(URI uri) {
        return uri.getHost().toLowerCase(Locale.ROOT);
    }

    private int normalizePort(URI uri) {
        if (uri.getPort() != -1) {
            return uri.getPort();
        }
        return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
    }

    private boolean isRedirect(int responseCode) {
        return responseCode == HttpURLConnection.HTTP_MOVED_PERM
                || responseCode == HttpURLConnection.HTTP_MOVED_TEMP
                || responseCode == HttpURLConnection.HTTP_SEE_OTHER
                || responseCode == 307
                || responseCode == 308;
    }

}