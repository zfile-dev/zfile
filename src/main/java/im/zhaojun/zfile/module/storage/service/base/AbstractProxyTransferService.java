package im.zhaojun.zfile.module.storage.service.base;

import cn.hutool.extra.spring.SpringUtil;
import im.zhaojun.zfile.module.storage.annotation.FileOperatorCheck;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.net.rest.config.RestClientProfile;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.net.rest.throttle.TransferRateLimiter;
import im.zhaojun.zfile.core.util.FileUtils;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.NumberUtils;
import im.zhaojun.zfile.core.util.RequestHolder;
import im.zhaojun.zfile.core.util.RequestUtils;
import im.zhaojun.zfile.module.storage.util.ProxyDownloadUrlUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.storage.service.NetworkProxyService;
import im.zhaojun.zfile.module.storage.service.ProxyDownloadLimitResolver;
import im.zhaojun.zfile.module.storage.model.param.OptionalProxyTransferParam;
import im.zhaojun.zfile.module.storage.model.param.ProxyTransferParam;
import im.zhaojun.zfile.module.storage.model.param.RestClientParam;
import im.zhaojun.zfile.module.storage.service.ProxyUploadLimitResolver;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseDirectory;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.apache.hc.core5.http.io.EofSensorInputStream;
import org.apache.commons.io.input.BoundedInputStream;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRange;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.util.StreamUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 代理传输数据(上传/下载) Service
 *
 * @author zhaojun
 */
@Slf4j
public abstract class AbstractProxyTransferService<P extends ProxyTransferParam> extends AbstractBaseFileService<P>{

    private static final Pattern CONTENT_RANGE = Pattern.compile("bytes (\\d+)-(\\d+)/(\\d+)", Pattern.CASE_INSENSITIVE);

    private static final int DOWNLOAD_ERROR_RESPONSE_PREVIEW_BYTES = 4096;

    /**
     * 在存储源下载连接仍有效时同步消费文件流.
     */
    @FunctionalInterface
    public interface DownloadStreamConsumer {

        /**
         * 消费文件输入流.
         *
         * @param   inputStream
         *          当前文件输入流
         * @throws  IOException
         *          读取或消费文件流失败
         */
        void accept(InputStream inputStream) throws IOException;

    }

    /**
     * 按区间读取文件内容的读取器，供服务端只需要文件局部内容的场景使用。
     */
    public interface RangeReader extends Closeable {

        /**
         * 从文件指定位置读取数据。
         *
         * @param   position
         *          文件内的起始字节位置
         * @param   buffer
         *          目标缓冲区
         * @param   offset
         *          缓冲区起始下标
         * @param   length
         *          最多读取的字节数
         * @return  实际读取的字节数；起始位置位于文件末尾或之后时返回 -1
         * @throws  RangeReadUnsupportedException
         *          存储源或其服务端不能按区间返回数据
         * @throws  IOException
         *          网络中断、连接超时等读取失败，可以重试
         */
        int read(long position, byte[] buffer, int offset, int length) throws IOException;

    }

    /**
     * 存储源或其服务端不能按区间返回数据，例如 HTTP 服务端以 200 返回完整文件而不是 206、Content-Range 起始位置与请求不一致、
     * FTP 服务端拒绝 REST 命令。重试同一请求不会改变结果，与可重试的普通 {@link IOException} 区分。
     */
    public static class RangeReadUnsupportedException extends IOException {

        public RangeReadUnsupportedException(String message) {
            super(message);
        }

    }

    public static final String REQUEST_ATTRIBUTE_REDIRECT_PROXY_LIMIT_SPEED = "_redirectProxyLimitSpeed";

    public static final String REQUEST_ATTRIBUTE_VALIDATED_PROXY_LIMIT_SPEED = "_validatedProxyLimitSpeed";

    public static final String REQUEST_ATTRIBUTE_PROXY_UPLOAD_LIMITED = "_proxyUploadLimited";


    public static final String PROXY_DOWNLOAD_LINK_PREFIX = "/pd";

    public static final String REQUEST_ATTRIBUTE_PROXY_DOWNLOAD_RULE_USER_ID =
            "zfile.proxy-download.rule-user-id";


    public static final String PROXY_UPLOAD_LINK_PREFIX = "/file/upload";

    @Resource
    private SystemConfigService systemConfigService;


    @Resource
    private StorageSourceService storageSourceService;

    @Resource
    private ProxyDownloadLimitResolver proxyDownloadLimitResolver;

    @Resource
    private ProxyUploadLimitResolver proxyUploadLimitResolver;

    @Resource
    private NetworkProxyService networkProxyService;


    /**
     * 将存储源关联的出站代理配置应用到 RestClient。
     *
     * @param   builder
     *          RestClient 配置构建器
     */
    protected void applyNetworkProxy(RestClientProfile.RestClientProfileBuilder builder) {
        if (param instanceof RestClientParam restClientParam) {
            builder.proxyConfig(networkProxyService.resolveProxyConfig(restClientParam.getProxyId()));
        }
    }


    /**
     * 应用存储源 RestClient 的通用配置：按存储源 ID 归属连接与日志，存储源参数中的超时设置，以及关联的出站代理.
     *
     * @param   builder
     *          RestClient 配置构建器
     */
    protected void applyStorageRestClientDefaults(RestClientProfile.RestClientProfileBuilder builder) {
        if (storageId != null) {
            builder.storageId(storageId.longValue());
        }
        if (param instanceof RestClientParam restClientParam) {
            restClientParam.applyTo(builder);
        }
        applyNetworkProxy(builder);
    }


    /**
     * 按 proxyId 获取出站代理配置，规则见 {@link NetworkProxyService#resolveProxyConfig}。
     *
     * @param   proxyId
     *          代理池记录 ID, 可空
     *
     * @return  解析后的代理配置
     */
    protected ProxyConfig resolveProxyConfig(Integer proxyId) {
        return networkProxyService.resolveProxyConfig(proxyId);
    }


    /**
     * 生成携带最终限速快照的代理下载 URL。
     *
     * @param   pathAndName
     *          文件路径及文件名称
     *
     * @return  携带最终限速快照的签名代理下载 URL
     */
    public String getProxyDownloadUrl(String pathAndName) {
        return getProxyDownloadUrl(pathAndName, false);
    }


    /**
     * 生成携带最终限速快照的代理下载 URL，可使用存储源配置的下载域名。
     *
     * @param   pathAndName
     *          文件路径及文件名称
     *
     * @param   useParamDomain
     *          是否使用存储源参数中的域名替换系统配置中的域名作为下载地址
     *
     * @return  携带最终限速快照的签名代理下载 URL
     */
    public String getProxyDownloadUrl(String pathAndName, boolean useParamDomain) {
        FileUtils.checkPathSecurity(pathAndName);
        Integer effectiveLimit = resolveProxyLimitSnapshotForUrlGeneration();
        Integer ruleUserId = getIntegerRequestAttribute(REQUEST_ATTRIBUTE_PROXY_DOWNLOAD_RULE_USER_ID);
        if (ruleUserId == null) {
            ruleUserId = im.zhaojun.zfile.module.user.util.ZFileAuthUtil.getCurrentUserId();
        }
        String signature = param.isProxyPrivate()
                ? ProxyDownloadUrlUtils.generatorSignature(storageId, pathAndName,
                param.getProxyTokenTime(), effectiveLimit, true, ruleUserId)
                : ProxyDownloadUrlUtils.generatorPermanentSignature(storageId, pathAndName,
                effectiveLimit, ruleUserId);
        String prefix = useParamDomain && StringUtils.isNotEmpty(param.getDomain()) ? param.getDomain()
                : StringUtils.concat(systemConfigService.getAxiosFromDomainOrSetting(), PROXY_DOWNLOAD_LINK_PREFIX,
                        storageSourceService.findStorageKeyById(storageId));
        return ProxyDownloadUrlUtils.buildSignedUrl(prefix, pathAndName, signature);
    }

    /**
     * 解析当前用户在当前存储源下的最终代理下载限速。
     *
     * @return  最终限速，单位 KB/s，0 表示不限速
     */
    public Integer resolveCurrentProxyLimitSpeed() {
        return proxyDownloadLimitResolver.resolve(storageId, param.getProxyLimitSpeed());
    }

    /**
     * 解析当前用户在当前存储源下的最终代理上传限速。
     *
     * @return  最终限速，单位 KB/s，0 表示不限速
     */
    public Integer resolveCurrentProxyUploadLimitSpeed() {
        return proxyUploadLimitResolver.resolve(storageId, param.getProxyUploadLimitSpeed());
    }


    /**
     * 获取默认代理上传 URL.
     *
     * @param   path
     *          文件路径
     *
     * @param   name
     *          文件名称
     *
     * @return  默认的代理上传 URL
     */
    public String getProxyUploadUrl(String path, String name) {
        String domain = systemConfigService.getAxiosFromDomainOrSetting();
        String storageKey = storageSourceService.findStorageKeyById(storageId);

        Map<String, Object> query = new LinkedHashMap<>();

        String fullPath = StringUtils.concat(path, name);

        // 以 . 开头的文件名, 代表是隐藏文件, 需要特殊处理为参数形式，不然会被安全拦截.
        if (name.startsWith(".")) {
            query.put("filename", name);
            fullPath = path;
        }

        String uploadUrl = StringUtils.concat(domain, PROXY_UPLOAD_LINK_PREFIX, storageKey, StringUtils.encodeAllIgnoreSlashes(fullPath));

        return RestClientSupport.appendQueryParams(uploadUrl, query);
    }

    /** 站内临时代理链接会被重写，自定义域名仍由驱动生成原始地址。 */
    public boolean canDeferPresigning() {
        return isProxyDownloadEnabled() && StringUtils.isEmpty(param.getDomain()) && isProxyDownloadSignatureRequired();
    }

    @FileOperatorCheck(FileOperatorTypeEnum.AVAILABLE)
    public List<FileItemResult> listMetadataForBrowse(BrowseDirectory directory) throws Exception {
        try (var ignored = StorageContextFlag.METADATA_ONLY.enter()) {
            return listForBrowse(directory);
        }
    }

    /**
     * 服务端代理下载地址在启用限时签名或用户级代理下载限速时不是永久地址；未走代理下载时由
     * {@link #isDirectDownloadUrlPermanent()} 判断存储源直链。
     *
     * @return  下载地址是否永久有效
     */
    @Override
    public boolean isDownloadUrlPermanent() {
        if (isProxyDownloadEnabled()) {
            return !isProxyDownloadSignatureRequired();
        }
        return isDirectDownloadUrlPermanent();
    }

    /**
     * 未走服务端代理下载时的下载地址是否永久有效。默认的直链是下载域名拼接文件路径或站内跳转地址，视为永久。
     *
     * @return  直链是否永久有效
     */
    protected boolean isDirectDownloadUrlPermanent() {
        return true;
    }

    /**
     * 配置了下载域名时返回域名拼接文件路径的直链，否则返回服务端代理下载地址。
     *
     * @param   pathAndName
     *          文件路径及文件名称
     *
     * @return  下载地址
     */
    @Override
    public String getDownloadUrl(String pathAndName) {
        if (StringUtils.isNotBlank(param.getDomain())) {
            return StringUtils.concat(param.getDomain(), StringUtils.encodeAllIgnoreSlashes(pathAndName));
        }
        return getProxyDownloadUrl(pathAndName);
    }

    @Override
    public String resolveLinkDownloadUrl(String storageFilePath) {
        // 站内代理会直接读取文件，可按实际响应判断下载结果，避免额外的远端查询。
        if (isProxyDownloadEnabled() && StringUtils.isBlank(param.getDomain())) {
            return getDownloadUrl(storageFilePath);
        }
        return super.resolveLinkDownloadUrl(storageFilePath);
    }

    /**
     * 当前存储源是否使用服务端代理下载，生成下载地址和访问 `/pd/{storageKey}/**` 都以此为准。
     * 下载域名为空或只含空白时视为未配置；可代理下载也可直连的存储源还需开启代理下载。
     *
     * @return  是否使用服务端代理下载
     */
    public boolean isProxyDownloadEnabled() {
        if (param instanceof OptionalProxyTransferParam optionalProxyTransferParam) {
            return optionalProxyTransferParam.isEnableProxyDownload()
                    && StringUtils.isBlank(optionalProxyTransferParam.getDomain());
        }
        return StringUtils.isBlank(param.getDomain());
    }

    /**
     * 当前存储源是否启用了服务端代理上传入口。
     *
     * @return  是否允许通过服务端代理上传
     */
    public boolean isProxyUploadEnabled() {
        if (param instanceof OptionalProxyTransferParam optionalProxyTransferParam) {
            return optionalProxyTransferParam.isEnableProxyUpload();
        }
        return true;
    }

    /**
     * 判断限时签名或用户限速是否阻止代理下载链接作为永久链接复用。
     * 无论结果如何，下载入口都必须校验签名。
     *
     * @return  是否启用了限时签名或用户级代理下载限速
     */
    public boolean isProxyDownloadSignatureRequired() {
        return param.isProxyPrivate() || proxyDownloadLimitResolver.hasCustomLimitConfig(storageId);
    }

    /**
     * 根据当前用户的代理上传限速配置包装输入流。
     *
     * @param   inputStream
     *          原始上传输入流
     *
     * @return  已按限速配置包装后的输入流
     */
    public InputStream wrapProxyUploadInputStream(InputStream inputStream) {
        TransferRateLimiter rateLimiter = SpringUtil.getBean(TransferRateLimiter.class);
        Integer limitSpeed = rateLimiter.resolveLimit(this::resolveCurrentProxyUploadLimitSpeed);
        return limitSpeed == null ? inputStream : rateLimiter.limit(inputStream, limitSpeed);
    }

    /**
     * 获取代理下载限速，优先使用已校验的签名快照，缺少快照时使用存储源默认值。
     *
     * @return  最终限速，单位 KB/s，null 或小于等于 0 表示不限速
     */
    protected Integer getEffectiveProxyLimitSpeed() {
        Integer storageLimitSpeed = param.getProxyLimitSpeed();
        Integer signedLimitSpeed = getIntegerRequestAttribute(REQUEST_ATTRIBUTE_VALIDATED_PROXY_LIMIT_SPEED);
        if (signedLimitSpeed == null) {
            return storageLimitSpeed;
        }

        // 快照已包含用户覆盖或存储源继承的结果，下载时直接使用签发值。
        return NumberUtils.positiveOrZero(signedLimitSpeed);
    }

    private Integer resolveProxyLimitSnapshotForUrlGeneration() {
        Integer redirectLimitSpeed = getIntegerRequestAttribute(REQUEST_ATTRIBUTE_REDIRECT_PROXY_LIMIT_SPEED);
        if (redirectLimitSpeed != null) {
            return redirectLimitSpeed;
        }
        return resolveCurrentProxyLimitSpeed();
    }

    private Integer getIntegerRequestAttribute(String attributeName) {
        try {
            ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attrs != null) {
                Object attrValue = attrs.getRequest().getAttribute(attributeName);
                if (attrValue != null) {
                    return Integer.parseInt(attrValue.toString());
                }
            }
        } catch (NumberFormatException e) {
            log.warn("无效的代理下载限速属性值, attributeName: {}", attributeName);
        }
        return null;
    }

    /**
     * 上传文件。inputStream 由调用方创建并在上传结束后关闭，实现方只需读取。
     *
     * @param   pathAndName
     *          文件上传路径
     *
     * @param   inputStream
     *          文件流（调用方负责关闭）
     *
     * @param   size
     *          文件大小
     */
    @FileOperatorCheck(FileOperatorTypeEnum.UPLOAD)
    public abstract void uploadFile(String pathAndName, InputStream inputStream, Long size) throws Exception;


    /**
     * 代理下载指定文件.
     *
     * @param   pathAndName
     *          已相对 {@code param.basePath} 的绝对文件路径及名称 (已包含 userRootPath / sharePath)
     *
     * @return  文件响应.
     */
    public abstract ResponseEntity<org.springframework.core.io.Resource> downloadToStream(String pathAndName) throws Exception;


    /**
     * 同步消费指定文件的完整下载流（供服务端内部读取，禁止写入 HTTP 响应与使用 Range）。
     * <p>
     * 若存储源的 {@link #downloadToStream} 会向 HTTP 响应写数据，则必须重写本方法。
     *
     * @param   pathAndName
     *          相对 {@code param.basePath} 的绝对文件路径（已含 userRootPath）
     * @param   consumer
     *          文件流同步消费者
     */
    public void consumeDownloadStream(String pathAndName, DownloadStreamConsumer consumer) throws Exception {
        Objects.requireNonNull(consumer, "consumer must not be null");
        ResponseEntity<org.springframework.core.io.Resource> response = downloadToStream(pathAndName);
        org.springframework.core.io.Resource body = response == null ? null : response.getBody();
        if (body == null) {
            throw new IllegalStateException("存储源内部下载响应体为空: " + pathAndName);
        }
        try (InputStream inputStream = body.getInputStream()) {
            consumer.accept(inputStream);
        }
    }


    /**
     * 打开文件的区间读取器。存储源类型不支持按区间读取时返回 null，调用方改为读取完整文件；
     * 存储源类型支持但其服务端实际不按区间返回数据时，由读取器在读取时抛出 {@link RangeReadUnsupportedException}。
     *
     * @param   pathAndName
     *          相对 {@code param.basePath} 的绝对文件路径（已含 userRootPath）
     * @return  区间读取器，由调用方关闭；不支持时返回 null
     * @throws  RangeReadUnsupportedException
     *          打开时已确认服务端不能按区间返回数据
     * @throws  Exception
     *          打开文件失败
     */
    public RangeReader openRangeReader(String pathAndName) throws Exception {
        return null;
    }

    /**
     * 生成读取 {@code [position, position + length)} 的 Range 请求头。
     *
     * @param   position
     *          起始字节位置
     * @param   length
     *          读取的字节数，大于 0
     * @return  Range 请求头的值
     */
    protected static String rangeHeaderValue(long position, int length) {
        return "bytes=" + position + "-" + (position + length - 1);
    }

    /**
     * 发送带 Range 请求头的请求并读取响应体，规则见 {@link #readRangeResponse}。
     *
     * @param   request
     *          已设置地址和鉴权信息的请求
     * @param   position
     *          文件内的起始字节位置
     * @param   buffer
     *          目标缓冲区
     * @param   offset
     *          缓冲区起始下标
     * @param   length
     *          最多读取的字节数
     * @return  实际读取的字节数；起始位置位于文件末尾或之后时返回 -1
     * @throws  RangeReadUnsupportedException
     *          存储源没有按区间返回数据
     * @throws  IOException
     *          请求失败或服务端返回错误状态码
     */
    protected static int readRange(RestClient.RequestHeadersSpec<?> request, long position, byte[] buffer,
                                   int offset, int length) throws IOException {
        if (length == 0) {
            return 0;
        }
        try {
            Integer read = request.header(HttpHeaders.RANGE, rangeHeaderValue(position, length))
                    .exchange((_, response) -> {
                        InputStream body = response.getBody();
                        try {
                            return readRangeResponse(response.getStatusCode().value(),
                                    response.getHeaders().getFirst(HttpHeaders.CONTENT_RANGE), body, position, buffer,
                                    offset, length);
                        } catch (IOException e) {
                            abortResponse(body);
                            throw e;
                        }
                    });
            return read == null ? -1 : read;
        } catch (RestClientException e) {
            if (e.getCause() instanceof IOException cause) {
                throw cause;
            }
            throw new IOException("按区间读取失败: " + e.getMessage(), e);
        }
    }

    /**
     * 读取区间请求的响应体。
     *
     * <p>状态码 416 表示起始位置在文件末尾或之后，返回 -1。206 以外的成功响应，以及 Content-Range 起始位置与请求不一致的 206 响应，
     * 抛出 {@link RangeReadUnsupportedException}：存储源忽略 Range 时会以 200 返回从文件开头开始的完整内容，
     * 不能当作请求位置的数据使用。206 响应缺少 Content-Range 时按状态码认定已按区间返回。
     * 错误状态码（如 403、404、503）与是否支持区间读取无关，抛出普通 IOException。</p>
     *
     * @param   statusCode
     *          HTTP 状态码
     * @param   contentRange
     *          Content-Range 响应头，可为 null
     * @param   body
     *          响应体，由调用方关闭
     * @param   position
     *          请求的起始字节位置
     * @param   buffer
     *          目标缓冲区
     * @param   offset
     *          缓冲区起始下标
     * @param   length
     *          最多读取的字节数
     * @return  实际读取的字节数；起始位置位于文件末尾或之后时返回 -1
     * @throws  RangeReadUnsupportedException
     *          存储源没有按区间返回数据
     * @throws  IOException
     *          服务端返回错误状态码，或读取响应体失败
     */
    protected static int readRangeResponse(int statusCode, String contentRange, InputStream body, long position,
                                           byte[] buffer, int offset, int length) throws IOException {
        if (statusCode == 416) {
            return -1;
        }
        if (statusCode < 200 || statusCode >= 300) {
            throw new IOException("按区间读取失败, HTTP 状态码: " + statusCode);
        }
        if (statusCode != 206) {
            throw new RangeReadUnsupportedException("存储源未按区间返回数据, HTTP 状态码: " + statusCode);
        }
        if (contentRange != null && parseContentRangeStart(contentRange) != position) {
            throw new RangeReadUnsupportedException("存储源返回的区间与请求不一致, 请求起始位置: " + position
                    + ", Content-Range: " + contentRange);
        }
        int read = body.readNBytes(buffer, offset, length);
        return read == 0 ? -1 : read;
    }

    /**
     * 断开响应所在的连接，不读取剩余响应体。
     *
     * <p>RestClient 关闭响应时会先读完剩余响应体以复用连接；存储源忽略 Range 返回完整文件时，这会把整个文件读一遍。
     * 断开后关闭响应时读取会立即失败，连接不再复用。</p>
     */
    private static void abortResponse(InputStream body) {
        if (body instanceof EofSensorInputStream stream) {
            try {
                stream.abort();
            } catch (IOException e) {
                log.debug("断开区间读取响应连接失败", e);
            }
        }
    }

    private static long parseContentRangeStart(String contentRange) throws RangeReadUnsupportedException {
        String value = contentRange.trim();
        int dash = value.indexOf('-');
        if (!value.regionMatches(true, 0, "bytes ", 0, 6) || dash < 0) {
            throw new RangeReadUnsupportedException("无法解析 Content-Range: " + contentRange);
        }
        try {
            return Long.parseLong(value.substring(6, dash).trim());
        } catch (NumberFormatException e) {
            throw new RangeReadUnsupportedException("无法解析 Content-Range: " + contentRange);
        }
    }


    /**
     * 在 RestClient 上游响应关闭前同步消费文件流.
     *
     * @param   response
     *          RestClient 上游响应
     * @param   consumer
     *          文件流同步消费者
     * @throws  IOException
     *          读取或消费响应体失败
     */
    protected void consumeClientHttpResponseBody(ClientHttpResponse response,
                                                 DownloadStreamConsumer consumer) throws IOException {
        int statusCode = response.getStatusCode().value();
        if (!response.getStatusCode().is2xxSuccessful() || statusCode == 206) {
            throw downloadFailure(response);
        }
        try (InputStream inputStream = response.getBody()) {
            consumer.accept(inputStream);
        }
    }

    /**
     * 上游下载响应不可用时的异常，信息含状态码和响应体前 4096 字节的脱敏摘要。
     *
     * @param   response
     *          上游下载响应
     *
     * @return  下载失败异常
     *
     * @throws  IOException
     *          读取响应体失败
     */
    protected static SystemException downloadFailure(ClientHttpResponse response) throws IOException {
        String responseBody = new String(
                response.getBody().readNBytes(DOWNLOAD_ERROR_RESPONSE_PREVIEW_BYTES),
                StandardCharsets.UTF_8);
        return new SystemException("下载文件失败, HTTP 状态码: " + response.getStatusCode().value()
                + ", 响应摘要: " + LogSanitizer.summarize(responseBody));
    }


    /**
     * 解析当前请求生效的多线程下载/断点续传开关：具备对应授权时使用配置值，否则回落至存储源默认值。
     *
     * @param   configured
     *          存储源保存的开关值
     * @param   defaultValue
     *          未授权或开源版回落的默认值
     * @return  当前请求生效的开关值
     */
    protected boolean isEffectiveEnableRange(boolean configured, boolean defaultValue) {
        if (configured == defaultValue) {
            return defaultValue;
        }
        TransferRateLimiter rateLimiter;
        try {
            rateLimiter = SpringUtil.getBean(TransferRateLimiter.class);
        } catch (Exception e) {
            return defaultValue;
        }
        return rateLimiter != null ? rateLimiter.resolveEnableRange(configured, defaultValue) : defaultValue;
    }


    protected record DownloadRequest(boolean rangeEnabled, HttpRange range) {

        public String rangeHeader() {
            return range == null ? null : HttpRange.toString(List.of(range));
        }

    }

    protected static DownloadRequest downloadRequest(boolean enableRange) {
        if (!enableRange || !(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            return new DownloadRequest(enableRange, null);
        }
        try {
            return new DownloadRequest(true, RequestUtils.getRequestRange(attributes.getRequest()));
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "下载区间格式无效", e);
        }
    }

    protected static void rangeNotSatisfiable(String contentRange) {
        HttpServletResponse response = RequestHolder.getResponse();
        response.setStatus(HttpServletResponse.SC_REQUESTED_RANGE_NOT_SATISFIABLE);
        if (contentRange != null) {
            response.setHeader(HttpHeaders.CONTENT_RANGE, contentRange);
        }
    }

    protected static long validateRange(HttpRange range, String contentRange, long length) throws IOException {
        Matcher match = CONTENT_RANGE.matcher(contentRange == null ? "" : contentRange);
        if (range == null || !match.matches()) {
            throw new RangeReadUnsupportedException("上游下载响应缺少有效的 Content-Range");
        }
        try {
            long start = Long.parseLong(match.group(1));
            long end = Long.parseLong(match.group(2));
            long total = Long.parseLong(match.group(3));
            if (start != range.getRangeStart(total) || end < start || end > range.getRangeEnd(total)
                    || (length >= 0 && length != end - start + 1)) {
                throw new RangeReadUnsupportedException("上游返回的下载区间与请求或响应长度不一致");
            }
            return end - start + 1;
        } catch (NumberFormatException e) {
            throw new IOException("上游下载响应的 Content-Range 超出有效范围", e);
        }
    }

    /** 临时下载地址可能忽略 Range，也可能缩短本次返回的区间，写出前以实际响应为准。 */
    protected void downloadHttpFile(RestClient.RequestHeadersSpec<?> request, String fileName,
                                    DownloadRequest download, Long knownSize) {
        request.header(HttpHeaders.ACCEPT_ENCODING, "identity");
        if (download.range() != null) {
            request.header(HttpHeaders.RANGE, download.rangeHeader());
        }
        request.exchange((_, response) -> {
            int status = response.getStatusCode().value();
            HttpHeaders headers = response.getHeaders();
            String contentRange = headers.getFirst(HttpHeaders.CONTENT_RANGE);
            if (status == 416) {
                abortResponse(response.getBody());
                rangeNotSatisfiable(contentRange);
                return null;
            }
            if (status != 200 && status != 206) {
                throw downloadFailure(response);
            }
            String encoding = headers.getFirst(HttpHeaders.CONTENT_ENCODING);
            if (StringUtils.isNotEmpty(encoding)) {
                RequestHolder.getResponse().setHeader(HttpHeaders.CONTENT_ENCODING, encoding);
            }
            long length = headers.getContentLength();
            if (status == 200 && length < 0 && knownSize != null) {
                length = knownSize;
            }
            InputStream body = response.getBody();
            writeRemoteFile(body, fileName, download, status, contentRange, length, () -> abortResponse(body));
            return null;
        });
    }

    protected void writeRemoteFile(InputStream source, String fileName, DownloadRequest download, int status,
                                   String contentRange, long length, Runnable abort) throws IOException {
        boolean complete = false;
        try {
            Long fullSize = null;
            long limit = -1;
            if (status == 206) {
                limit = validateRange(download.range(), contentRange, length);
                HttpServletResponse response = RequestHolder.getResponse();
                response.setStatus(HttpServletResponse.SC_PARTIAL_CONTENT);
                response.setHeader(HttpHeaders.ACCEPT_RANGES, "bytes");
                response.setHeader(HttpHeaders.CONTENT_RANGE, contentRange);
                response.setContentLengthLong(limit);
            } else if (status == 200) {
                if (download.range() != null && length >= 0 && download.range().getRangeStart(length) >= length) {
                    rangeNotSatisfiable("bytes */" + length);
                    return;
                }
                // 只有完整响应才交给 writeFile 按客户端区间截取，206 已经从目标偏移开始。
                fullSize = download.rangeEnabled() && length >= 0 ? length : null;
            } else {
                throw new IOException("下载失败，HTTP 状态码: " + status);
            }
            // 隔离 writeFile 的 close，未读完时必须在 HTTP 客户端回收连接前中止传输。
            var body = BoundedInputStream.builder().setInputStream(source).setMaxCount(limit).setPropagateClose(false).get();
            RequestHolder.writeFile(body, fileName, fullSize, getEffectiveProxyLimitSpeed(), status == 206, param.isProxyLinkForceDownload());
            complete = length >= 0 && body.getCount() == length;
        } finally {
            if (!complete) {
                abort.run();
            }
        }
    }

    /**
     * 将上游下载响应的状态码、响应头和响应体写入当前请求的响应，并按代理下载限速包装输出流.
     *
     * @param   clientResponse
     *          上游下载响应
     * @param   enableRange
     *          是否允许分片下载；为 false 时不透传 Accept-Ranges / Content-Range，避免客户端发起分片(多线程)请求
     * @throws  IOException
     *          读取上游响应或写出响应失败
     */
    protected void writeDownloadResponse(ClientHttpResponse clientResponse, boolean enableRange) throws IOException {
        HttpStatusCode statusCode = clientResponse.getStatusCode();
        HttpServletResponse response = RequestHolder.getResponse();
        response.setStatus(statusCode.value());
        clientResponse.getHeaders().forEach((key, values) -> {
            if (!enableRange && (HttpHeaders.ACCEPT_RANGES.equalsIgnoreCase(key) || HttpHeaders.CONTENT_RANGE.equalsIgnoreCase(key))) {
                return;
            }
            response.setHeader(key, String.join(",", values));
        });

        InputStream inputStream = clientResponse.getBody();
        try {
            OutputStream outputStream = response.getOutputStream();
            TransferRateLimiter rateLimiter = SpringUtil.getBean(TransferRateLimiter.class);
            Integer limitSpeedKB = rateLimiter.resolveLimit(this::getEffectiveProxyLimitSpeed);
            if (limitSpeedKB != null) {
                outputStream = rateLimiter.limit(outputStream, limitSpeedKB);
            }
            StreamUtils.copy(inputStream, outputStream);
        } catch (IOException | RuntimeException e) {
            abortResponse(inputStream);
            throw e;
        }
    }


    /**
     * 相对存储源基础目录上传文件，不拼用户根目录。
     *
     * @param   pathAndName
     *          相对 {@code param.basePath} 的文件路径及名称（不含 user rootPath）
     *
     * @param   inputStream
     *          文件流
     *
     * @param   size
     *          文件大小
     */
    public void uploadFileToStorageRoot(String pathAndName, InputStream inputStream, Long size) throws Exception {
        try (StorageContextFlag.Scope ignored = StorageContextFlag.ROOT_IO.enter()) {
            uploadFile(pathAndName, inputStream, size);
        }
    }

    /**
     * 在存储源根目录创建目录，不受用户 rootPath 影响。
     *
     * @param   path
     *          父目录路径（相对 {@code param.basePath}）
     *
     * @param   name
     *          目录名
     *
     * @return  是否创建成功
     */
    public boolean newFolderInStorageRoot(String path, String name) {
        try (StorageContextFlag.Scope ignored = StorageContextFlag.ROOT_IO.enter()) {
            return newFolder(path, name);
        }
    }

    /**
     * 删除存储源根目录下的文件，不受用户 rootPath 影响。
     *
     * @param   path
     *          父目录路径（相对 {@code param.basePath}）
     *
     * @param   name
     *          文件名
     *
     * @return  是否删除成功
     */
    public boolean deleteFileInStorageRoot(String path, String name) {
        try (StorageContextFlag.Scope ignored = StorageContextFlag.ROOT_IO.enter()) {
            return deleteFile(path, name);
        }
    }

    /**
     * 以 {@code param.basePath} 读取文件项.
     *
     * @param   pathAndName
     *          文件路径及名称（相对 {@code param.basePath}）
     *
     * @return  文件项，不存在返回 null
     */
    public FileItemResult getFileItemInStorageRoot(String pathAndName) {
        try (StorageContextFlag.Scope browse = StorageContextFlag.ROOT_BROWSE.enter();
             StorageContextFlag.Scope io = StorageContextFlag.ROOT_IO.enter()) {
            return getFileItem(pathAndName);
        }
    }

    protected SystemConfigService getSystemConfigService() {
        return systemConfigService;
    }

}