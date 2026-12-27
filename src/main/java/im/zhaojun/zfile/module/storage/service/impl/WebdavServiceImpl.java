package im.zhaojun.zfile.module.storage.service.impl;

import im.zhaojun.zfile.module.storage.driver.StoragePath;
import cn.hutool.core.exceptions.ExceptionUtil;
import cn.hutool.core.util.URLUtil;
import cn.hutool.extra.spring.SpringUtil;
import com.github.sardine.DavResource;
import com.github.sardine.impl.SardineException;
import com.github.sardine.impl.io.ContentLengthInputStream;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.core.io.EnsureContentLengthInputStreamResource;
import im.zhaojun.zfile.core.net.rest.throttle.TransferRateLimiter;
import im.zhaojun.zfile.core.util.DownloadPresentationResolver;
import im.zhaojun.zfile.core.util.ExceptionMessageUtils;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.constant.StorageSourceConnectionProperties;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.WebdavCopyFallbackLevel;
import im.zhaojun.zfile.module.storage.model.param.WebdavParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.model.result.WebdavCopyCapabilityResult;
import im.zhaojun.zfile.module.storage.service.ActiveContentSecurityService;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import im.zhaojun.zfile.module.storage.support.webdav.CustomSardine;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.apache.http.Header;
import org.apache.http.HttpEntity;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.util.EntityUtils;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRange;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * @author zhaojun
 */
@Service
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
@Slf4j
public class WebdavServiceImpl extends AbstractProxyTransferService<WebdavParam> {

    public static final Duration connectTimeoutSecond = Duration.ofSeconds(StorageSourceConnectionProperties.DEFAULT_CONNECTION_TIMEOUT_SECONDS);

    private static final byte[] COPY_PROBE_CONTENT = "zfile-webdav-copy-probe".getBytes(StandardCharsets.UTF_8);

    private CustomSardine sardine;

    @jakarta.annotation.Resource
    private ActiveContentSecurityService activeContentSecurityService;

    private String getRequestPath(String... strs) {
        return requestUrl(toStoragePath(StringUtils.concat(strs)));
    }

    private String requestUrl(StoragePath path) {
        return StringUtils.concat(param.getUrl(), StringUtils.encodeAllIgnoreSlashes(param.getBasePath()),
                StringUtils.encodeAllIgnoreSlashes(path.value()));
    }

    @SneakyThrows
    @Override
    public void init() {
        sardine = new CustomSardine(param.getUsername(), param.getPassword(), connectTimeoutSecond, null);
    }

    @Override
    public List<FileItemResult> fileList(String folderPath) throws Exception {
        FileUtils.checkPathSecurity(folderPath);

        List<FileItemResult> resultList = new ArrayList<>();

        String requestUrl = getRequestPath(folderPath);
        String requestPath = URLUtil.getPath(requestUrl);

        List<DavResource> resources = sardine.list(requestUrl);
        for (DavResource davResource : resources) {
            if (Objects.equals(StringUtils.concat(requestPath, StringUtils.SLASH),
                                StringUtils.concat(davResource.getPath(), StringUtils.SLASH))) {
                continue;
            }

            FileItemResult fileItemResult = davResourceToFileItem(davResource, folderPath);
            resultList.add(fileItemResult);
        }
        return resultList;
    }


    @Override
    public StorageTypeEnum getStorageTypeEnum() {
        return StorageTypeEnum.WEBDAV;
    }


    @Override
    public FileItemResult getFileItem(String pathAndName) {
        StoragePath path = toStoragePath(pathAndName);
        try {
            String requestUrl = requestUrl(path);

            List<DavResource> resources = sardine.list(requestUrl, 0);

            DavResource davResource = resources.isEmpty() ? null : resources.get(0);

            if (davResource == null) {
                return null;
            }

            String folderPath = FileUtils.getParentPath(pathAndName);
            return davResourceToFileItem(davResource, folderPath);
        } catch (Exception e) {
            if (e instanceof SardineException && ((SardineException) e).getStatusCode() == 404) {
                return null;
            }
            throw ExceptionUtil.wrapRuntime(e);
        }
    }

    @Override
    public boolean newFolder(String path, String name) {
        FileUtils.checkPathSecurity(path);
        FileUtils.checkNameSecurity(name);

        try {
            String requestPath = getRequestPath(path, name);
            sardine.createDirectory(requestPath + "/");
            return true;
        } catch (Exception e) {
            throw ExceptionUtil.wrapRuntime(e);
        }
    }

    @Override
    public boolean deleteFile(String path, String name) {
        FileUtils.checkPathSecurity(path);
        FileUtils.checkNameSecurity(name);

        try {
            sardine.delete(getRequestPath(path, name));
            return true;
        } catch (IOException e) {
            throw ExceptionUtil.wrapRuntime(e);
        }
    }

    @Override
    public boolean deleteFolder(String path, String name) {
        return deleteFile(path, name);
    }

    @Override
    public boolean renameFolder(String path, String name, String newName) {
        return moveFolder(path, name, path, newName);
    }

    @Override
    public boolean renameFile(String path, String name, String newName) {
        return moveFolder(path, name, path, newName);
    }


    @Override
    public boolean isProxyDownloadEnabled() {
        return !param.isRedirectMode() && StringUtils.isBlank(param.getDomain());
    }

    @Override
    public String getDownloadUrl(String pathAndName) {
        FileUtils.checkPathSecurity(pathAndName);
        if (param.isRedirectMode()) {
            return requestUrl(new StoragePath(pathAndName));
        }
        if (StringUtils.isNotBlank(param.getDomain())) {
            return StringUtils.concat(param.getDomain(), StringUtils.encodeAllIgnoreSlashes(StringUtils.concat(param.getBasePath(), pathAndName)));
        }
        return super.getProxyDownloadUrl(pathAndName);
    }


    @Override
    public ResponseEntity<Resource> downloadToStream(String pathAndName) throws IOException {
        String url = requestUrl(new StoragePath(pathAndName));
        try {
            return downloadFile(url, downloadHeaders(pathAndName));
        } catch (SardineException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND.value()) {
                throw new NotFoundAccessException(ErrorCode.BIZ_FILE_NOT_EXIST, e);
            }
            throw e;
        }
    }

    private ResponseEntity<Resource> downloadFile(String url, HttpHeaders headers) throws IOException {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
                && attributes.getRequest().getHeader(HttpHeaders.RANGE) != null) {
            List<HttpRange> ranges;
            try {
                var request = new ServletServerHttpRequest(attributes.getRequest());
                ranges = HttpRange.resolveRanges(request.getHeaders(), headers);
            } catch (IllegalArgumentException e) {
                return ResponseEntity.status(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE).build();
            }
            // 仅将单段请求交给 WebDAV，多段仍由 MVC 组装 multipart 响应。
            if (ranges.size() == 1) {
                return downloadRange(url, ranges.getFirst(), headers);
            }
        }

        ContentLengthInputStream source = (ContentLengthInputStream) sardine.get(url);
        return downloadResponse(HttpStatus.OK, headers, source, source.getLength());
    }

    @Override
    public void consumeDownloadStream(String pathAndName, DownloadStreamConsumer consumer) throws IOException {
        Objects.requireNonNull(consumer, "consumer must not be null");
        try (InputStream source = sardine.get(requestUrl(new StoragePath(pathAndName)))) {
            consumer.accept(limitDownload(source));
        }
    }

    private ResponseEntity<Resource> downloadRange(String url, HttpRange range, HttpHeaders headers) throws IOException {
        CloseableHttpResponse response = sardine.getRange(url, HttpRange.toString(List.of(range)));
        boolean handedOff = false;
        try {
            int status = response.getStatusLine().getStatusCode();
            Header contentRange = response.getFirstHeader(HttpHeaders.CONTENT_RANGE);
            if (status == 416) {
                var result = ResponseEntity.status(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE);
                if (contentRange != null) {
                    result.header(HttpHeaders.CONTENT_RANGE, contentRange.getValue());
                }
                return result.build();
            }
            if (status != 200 && status != 206) {
                throw new SardineException("WebDAV 下载失败", status, response.getStatusLine().getReasonPhrase());
            }
            HttpEntity entity = response.getEntity();
            if (entity == null) {
                throw new IOException("WebDAV 下载响应体为空");
            }
            long length = entity.getContentLength();
            if (status == 206) {
                length = validateRange(range, contentRange == null ? null : contentRange.getValue(), length);
                headers.set(HttpHeaders.CONTENT_RANGE, contentRange.getValue());
                headers.set(HttpHeaders.ACCEPT_RANGES, "bytes");
            } else if (length >= 0 && range.getRangeStart(length) >= length) {
                return ResponseEntity.status(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE)
                        .header(HttpHeaders.CONTENT_RANGE, "bytes */" + length).build();
            }

            InputStream body = new FilterInputStream(entity.getContent()) {

                @Override
                public void close() throws IOException {
                    // 拖动进度条会取消旧请求，直接关闭响应，避免 Apache HttpClient 读完剩余视频。
                    response.close();
                }

            };
            // 上游忽略 Range 时保留 200，由 MVC 在已知全长的流上截取区间。206 不会再次跳过前缀。
            var result = downloadResponse(HttpStatus.valueOf(status), headers, body, length);
            handedOff = true;
            return result;
        } finally {
            if (!handedOff) {
                response.close();
            }
        }
    }

    private ResponseEntity<Resource> downloadResponse(HttpStatus status, HttpHeaders headers, InputStream source, Long length) {
        InputStream body = limitDownload(source);
        var response = ResponseEntity.status(status).headers(headers);
        if (length != null && length >= 0) {
            return response.contentLength(length).body(new EnsureContentLengthInputStreamResource(body, length));
        }
        return response.body(new InputStreamResource(body));
    }

    private InputStream limitDownload(InputStream source) {
        TransferRateLimiter rateLimiter = SpringUtil.getBean(TransferRateLimiter.class);
        Integer limit = rateLimiter.resolveLimit(this::getEffectiveProxyLimitSpeed);
        return limit == null ? source : rateLimiter.limit(source, limit);
    }

    private HttpHeaders downloadHeaders(String pathAndName) {
        String fileName = FileUtils.getName(pathAndName);
        DownloadPresentationResolver.DownloadPresentation presentation =
                activeContentSecurityService.resolveDownloadPresentation(fileName, param.isProxyLinkForceDownload());
        ContentDisposition contentDisposition = ContentDisposition
                .builder(presentation.attachment() ? "attachment" : "inline")
                .filename(fileName, StandardCharsets.UTF_8)
                .build();

        HttpHeaders headers = new HttpHeaders();
        headers.setContentDisposition(contentDisposition);
        if (StringUtils.isNotBlank(presentation.contentSecurityPolicy())) {
            headers.set("Content-Security-Policy", presentation.contentSecurityPolicy());
        }
        if (presentation.noSniff()) {
            headers.set("X-Content-Type-Options", "nosniff");
        }
        headers.setContentType(presentation.contentType());
        return headers;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public RangeReader openRangeReader(String pathAndName) {
        FileUtils.checkPathSecurity(pathAndName);
        String url = requestUrl(new StoragePath(pathAndName));
        return new RangeReader() {

            @Override
            public int read(long position, byte[] buffer, int offset, int length) throws IOException {
                if (length == 0) {
                    return 0;
                }
                // 关闭未读完的响应会断开连接而不读取剩余内容；关闭响应体流则会先读完剩余内容，
                // 服务端忽略 Range 返回完整文件时会把整个文件读一遍，因此只在 206 响应读取完成后读完响应体以复用连接
                try (CloseableHttpResponse response = sardine.getRange(url, rangeHeaderValue(position, length))) {
                    HttpEntity entity = response.getEntity();
                    InputStream body = entity == null ? InputStream.nullInputStream() : entity.getContent();
                    Header contentRange = response.getFirstHeader(HttpHeaders.CONTENT_RANGE);
                    int read = readRangeResponse(response.getStatusLine().getStatusCode(),
                            contentRange == null ? null : contentRange.getValue(), body, position, buffer, offset, length);
                    EntityUtils.consume(entity);
                    return read;
                }
            }

            @Override
            public void close() {
            }

        };
    }

    @Override
    public String getUploadUrl(String path, String name, Long size) {
        FileUtils.checkPathSecurity(path, name);
        return super.getProxyUploadUrl(path, name);
    }

    @Override
    public void uploadFile(String pathAndName, InputStream inputStream, Long size) {
        FileUtils.checkPathSecurity(pathAndName);

        try {
            pathAndName = getRequestPath(pathAndName);
            sardine.put(pathAndName, inputStream, null, true, size);
        } catch (IOException e) {
            throw ExceptionUtil.wrapRuntime(e);
        }
    }

    private FileItemResult davResourceToFileItem(DavResource davResource, String folderPath) {
        FileItemResult fileItemResult = new FileItemResult();
        fileItemResult.setName(davResource.getName());
        fileItemResult.setTime(davResource.getModified());
        fileItemResult.setSize(davResource.getContentLength());
        fileItemResult.setType(davResource.isDirectory() ? FileTypeEnum.FOLDER : FileTypeEnum.FILE);
        fileItemResult.setPath(folderPath);
        fillFileItemDownloadUrl(fileItemResult, folderPath);
        return fileItemResult;
    }

    /**
     * 优先通过 WebDAV COPY 复制文件；不兼容时按配置尝试 COPY+MOVE 或流式下载再上传。
     *
     * @param   path
     *          源文件目录
     * @param   name
     *          源文件名
     * @param   targetPath
     *          目标文件目录
     * @param   targetName
     *          目标文件名
     * @return  是否复制成功
     */
    @Override
    public boolean copyFile(String path, String name, String targetPath, String targetName) {
        FileUtils.checkPathSecurity(path, targetPath);
        FileUtils.checkNameSecurity(name, targetName);

        String sourceRequestPath = getRequestPath(path, name);
        String targetRequestPath = getRequestPath(targetPath, targetName);
        WebdavCopyFallbackLevel fallbackLevel = param.getEffectiveCopyFallbackLevel();
        try {
            sardine.copy(sourceRequestPath, targetRequestPath);
            return true;
        } catch (IOException directCopyException) {
            if (!isCopyFallbackCandidate(directCopyException) || fallbackLevel == WebdavCopyFallbackLevel.NONE) {
                throw ExceptionUtil.wrapRuntime(directCopyException);
            }

            IOException lastException = directCopyException;
            if (fallbackLevel.allowsServerSideFallback() && !isSameFolder(path, targetPath)) {
                try {
                    copyFileByTemporaryCopyAndMove(path, sourceRequestPath, targetRequestPath);
                    log.info("WebDAV 直接 COPY 不兼容，已通过服务端 COPY+MOVE 完成，源目录: {}, 目标目录: {}",
                            path, targetPath);
                    return true;
                } catch (IOException serverSideFallbackException) {
                    serverSideFallbackException.addSuppressed(directCopyException);
                    lastException = serverSideFallbackException;
                }
            }

            if (fallbackLevel.allowsStreamFallback()) {
                try {
                    copyFileByStream(sourceRequestPath, targetRequestPath);
                    log.warn("WebDAV 服务端复制回退不可用，已流式下载再上传，将产生双倍文件流量，源目录: {}, 目标目录: {}",
                            path, targetPath);
                    return true;
                } catch (IOException streamFallbackException) {
                    streamFallbackException.addSuppressed(lastException);
                    throw ExceptionUtil.wrapRuntime(streamFallbackException);
                }
            }

            throw ExceptionUtil.wrapRuntime(lastException);
        }
    }

    /**
     * 在 WebDAV 基路径内创建临时文件，依次探测跨目录 COPY 及必要的 COPY+MOVE、流式回退。
     * 结束时清理临时目录，清理失败会在结果中报告。
     *
     * @return  WebDAV 文件复制能力探测结果
     */
    public WebdavCopyCapabilityResult probeCopyCapability() {
        long start = System.currentTimeMillis();
        WebdavCopyCapabilityResult result = new WebdavCopyCapabilityResult();
        String probeFolderName = ".zfile-copy-probe-" + UUID.randomUUID();
        String probeRootRequestPath = requestUrl(new StoragePath(StringUtils.concat(probeFolderName)));
        String sourceFolderRequestPath = requestUrl(new StoragePath(StringUtils.concat(probeFolderName, "source")));
        String targetFolderRequestPath = requestUrl(new StoragePath(StringUtils.concat(probeFolderName, "target")));
        String sourceRequestPath = requestUrl(new StoragePath(StringUtils.concat(probeFolderName, "source", "source.bin")));
        boolean probeRootCreated = false;
        try {
            sardine.createDirectory(probeRootRequestPath + StringUtils.SLASH);
            probeRootCreated = true;
            sardine.createDirectory(sourceFolderRequestPath + StringUtils.SLASH);
            sardine.createDirectory(targetFolderRequestPath + StringUtils.SLASH);
            sardine.put(sourceRequestPath, COPY_PROBE_CONTENT);
            probeDirectCopy(result, sourceRequestPath,
                    requestUrl(new StoragePath(StringUtils.concat(probeFolderName, "target", "direct.bin"))));
            if (Boolean.FALSE.equals(result.getDirectCopySupported())) {
                probeServerSideFallback(result, sourceFolderRequestPath, sourceRequestPath,
                        requestUrl(new StoragePath(StringUtils.concat(probeFolderName, "target", "server-side.bin"))));
            }
            if (Boolean.FALSE.equals(result.getServerSideFallbackSupported())) {
                probeStreamFallback(result, sourceRequestPath,
                        requestUrl(new StoragePath(StringUtils.concat(probeFolderName, "target", "stream.bin"))));
            }
        } catch (IOException e) {
            result.setSuccess(false);
            result.setMessage("创建或写入 WebDAV 探测文件失败: " + ExceptionMessageUtils.rootCauseSummary(e));
        } finally {
            result.setCleanupSuccess(!probeRootCreated || deleteProbeDirectory(probeRootRequestPath, probeFolderName));
            if (!result.isCleanupSuccess()) {
                result.setSuccess(false);
                result.setMessage(result.getMessage() + "；临时目录清理失败，请手动删除: " + probeFolderName);
            }
            result.setCostMs(System.currentTimeMillis() - start);
        }
        return result;
    }

    private void probeDirectCopy(WebdavCopyCapabilityResult result, String sourceRequestPath,
            String targetRequestPath) {
        try {
            sardine.copy(sourceRequestPath, targetRequestPath);
            result.setDirectCopySupported(true);
            result.setRecommendedFallbackLevel(WebdavCopyFallbackLevel.NONE.getValue());
            result.setSuccess(true);
            result.setMessage("跨目录 COPY 可用，无需启用复制回退");
        } catch (IOException e) {
            result.setDirectCopySupported(false);
            result.setMessage("跨目录 COPY 不可用: " + ExceptionMessageUtils.rootCauseSummary(e));
        }
    }

    private void probeServerSideFallback(WebdavCopyCapabilityResult result, String sourceFolderRequestPath,
            String sourceRequestPath, String targetRequestPath) {
        String temporaryRequestPath = StringUtils.concat(sourceFolderRequestPath, ".zfile-copy-probe.tmp");
        try {
            sardine.copy(sourceRequestPath, temporaryRequestPath);
            sardine.move(temporaryRequestPath, targetRequestPath);
            result.setServerSideFallbackSupported(true);
            result.setRecommendedFallbackLevel(WebdavCopyFallbackLevel.SERVER_SIDE.getValue());
            result.setSuccess(true);
            result.setMessage("跨目录 COPY 不可用，服务端 COPY+MOVE 回退可用，文件内容不经过 ZFile");
        } catch (IOException e) {
            deleteTemporaryFileAfterFailure(temporaryRequestPath, e);
            result.setServerSideFallbackSupported(false);
            result.setMessage(result.getMessage() + "；服务端 COPY+MOVE 回退不可用: "
                    + ExceptionMessageUtils.rootCauseSummary(e));
        }
    }

    private void probeStreamFallback(WebdavCopyCapabilityResult result, String sourceRequestPath,
            String targetRequestPath) {
        try {
            copyFileByStream(sourceRequestPath, targetRequestPath);
            result.setStreamFallbackSupported(true);
            result.setRecommendedFallbackLevel(WebdavCopyFallbackLevel.STREAM.getValue());
            result.setSuccess(true);
            result.setMessage("仅流式下载再上传回退可用，复制时会经过 ZFile 并产生双倍文件流量");
        } catch (IOException e) {
            result.setStreamFallbackSupported(false);
            result.setSuccess(false);
            result.setMessage(result.getMessage() + "；流式回退不可用: " + ExceptionMessageUtils.rootCauseSummary(e));
        }
    }

    /**
     * 通过源目录内临时副本和服务端 MOVE 完成跨目录文件复制. 用于部分 WebDAV 服务不支持跨目录 COPY，但支持同目录 COPY 与跨目录 MOVE 的情况。
     *
     * @param   sourceFolderPath
     *          源文件所在目录
     * @param   sourceRequestPath
     *          源文件 WebDAV 请求路径
     * @param   targetRequestPath
     *          目标文件 WebDAV 请求路径
     * @throws  IOException
     *          临时副本创建、移动或清理失败
     */
    private void copyFileByTemporaryCopyAndMove(String sourceFolderPath, String sourceRequestPath,
                                              String targetRequestPath) throws IOException {
        String temporaryFileName = ".zfile-copy-" + UUID.randomUUID() + ".tmp";
        String temporaryRequestPath = getRequestPath(sourceFolderPath, temporaryFileName);
        try {
            sardine.copy(sourceRequestPath, temporaryRequestPath);
            sardine.move(temporaryRequestPath, targetRequestPath);
        } catch (IOException operationException) {
            try {
                sardine.delete(temporaryRequestPath);
            } catch (SardineException cleanupException) {
                if (cleanupException.getStatusCode() != HttpStatus.NOT_FOUND.value()) {
                    operationException.addSuppressed(cleanupException);
                    log.warn("WebDAV 跨目录复制兼容失败后清理临时副本失败，源目录: {}, 临时文件名: {}",
                            sourceFolderPath, temporaryFileName, cleanupException);
                }
            } catch (IOException cleanupException) {
                operationException.addSuppressed(cleanupException);
                log.warn("WebDAV 跨目录复制兼容失败后清理临时副本失败，源目录: {}, 临时文件名: {}",
                        sourceFolderPath, temporaryFileName, cleanupException);
            }
            throw operationException;
        }
    }

    private void copyFileByStream(String sourceRequestPath, String targetRequestPath) throws IOException {
        try (InputStream sourceInputStream = sardine.get(sourceRequestPath)) {
            if (sourceInputStream instanceof ContentLengthInputStream contentLengthInputStream
                    && contentLengthInputStream.getLength() != null && contentLengthInputStream.getLength() >= 0) {
                sardine.put(targetRequestPath, sourceInputStream, null, true, contentLengthInputStream.getLength());
            } else {
                sardine.put(targetRequestPath, sourceInputStream, null, true);
            }
        }
    }

    private boolean deleteProbeDirectory(String probeRootRequestPath, String probeFolderName) {
        try {
            sardine.delete(probeRootRequestPath + StringUtils.SLASH);
            return true;
        } catch (SardineException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND.value()) {
                return true;
            }
            log.warn("WebDAV 复制能力探测临时目录清理失败，临时目录: {}", probeFolderName, e);
            return false;
        } catch (IOException e) {
            log.warn("WebDAV 复制能力探测临时目录清理失败，临时目录: {}", probeFolderName, e);
            return false;
        }
    }

    private void deleteTemporaryFileAfterFailure(String temporaryRequestPath, IOException operationException) {
        try {
            sardine.delete(temporaryRequestPath);
        } catch (SardineException cleanupException) {
            if (cleanupException.getStatusCode() != HttpStatus.NOT_FOUND.value()) {
                operationException.addSuppressed(cleanupException);
            }
        } catch (IOException cleanupException) {
            operationException.addSuppressed(cleanupException);
        }
    }

    private boolean isCopyFallbackCandidate(IOException exception) {
        if (!(exception instanceof SardineException sardineException)) {
            return false;
        }
        return sardineException.getStatusCode() == HttpStatus.BAD_REQUEST.value()
                || sardineException.getStatusCode() == HttpStatus.METHOD_NOT_ALLOWED.value()
                || sardineException.getStatusCode() == HttpStatus.NOT_IMPLEMENTED.value();
    }

    private boolean isSameFolder(String path, String targetPath) {
        return Objects.equals(StringUtils.concatTrimEndSlashes(path), StringUtils.concatTrimEndSlashes(targetPath));
    }

    @Override
    public boolean copyFolder(String path, String name, String targetPath, String targetName) {
        FileUtils.checkPathSecurity(path, targetPath);
        FileUtils.checkNameSecurity(name, targetName);

        try {
            sardine.copy(getRequestPath(path, name), getRequestPath(targetPath, targetName));
            return true;
        } catch (IOException e) {
            throw ExceptionUtil.wrapRuntime(e);
        }
    }

    @Override
    public boolean moveFile(String path, String name, String targetPath, String targetName) {
        return moveFolder(path, name, targetPath, targetName);
    }

    @Override
    public boolean moveFolder(String path, String name, String targetPath, String targetName) {
        FileUtils.checkPathSecurity(path, targetPath);
        FileUtils.checkNameSecurity(name, targetName);

        try {
            sardine.move(getRequestPath(path, name) + "/", getRequestPath(targetPath, targetName) + "/");
            return true;
        } catch (IOException e) {
            throw ExceptionUtil.wrapRuntime(e);
        }
    }

    @Override
    public StorageSourceMetadata getStorageSourceMetadata() {
        StorageSourceMetadata storageSourceMetadata = new StorageSourceMetadata();
        storageSourceMetadata.setUploadType(StorageSourceMetadata.UploadType.PROXY);
        return storageSourceMetadata;
    }


    @Override
    public void destroy() {
        if (sardine != null) {
            try {
                sardine.shutdown();
            } catch (IOException e) {
                log.error("WebDAV 服务关闭失败", e);
            }
        }
    }

}