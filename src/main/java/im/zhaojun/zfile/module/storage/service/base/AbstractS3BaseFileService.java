package im.zhaojun.zfile.module.storage.service.base;

import im.zhaojun.zfile.module.storage.service.query.model.BrowseDirectory;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.util.*;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.core.exception.biz.CorsBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.module.storage.annotation.FileOperatorCheck;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.constant.S3MultipartConstants;
import im.zhaojun.zfile.module.storage.constant.StorageSourceConnectionProperties;
import im.zhaojun.zfile.module.storage.model.bo.S3MultipartTokenPayload;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.dto.ZFileCORSRule;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.storage.driver.StoragePath;
import im.zhaojun.zfile.module.storage.driver.StorageBrowser.Entry;
import im.zhaojun.zfile.module.storage.driver.s3.BitifulMove;
import im.zhaojun.zfile.module.storage.driver.s3.S3StorageDriver;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.S3BaseParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.util.ProxyDownloadUrlUtils;
import im.zhaojun.zfile.module.storage.util.S3MultipartTokenUtils;
import im.zhaojun.zfile.module.storage.service.impl.S3ServiceImpl;
import im.zhaojun.zfile.module.storage.service.upload.UploadConflictStrategyContext;
import im.zhaojun.zfile.module.storage.support.S3ProxyHttpClients;
import im.zhaojun.zfile.module.storage.support.S3PutBucketCorsContentMd5Interceptor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.input.BoundedInputStream;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.awscore.AwsRequestOverrideConfiguration;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.interceptor.ExecutionInterceptor;
import software.amazon.awssdk.http.SdkHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.*;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedUploadPartRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.UploadPartPresignRequest;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.time.Duration;
import java.util.*;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * @author zhaojun
 */
@Slf4j
public abstract class AbstractS3BaseFileService<P extends S3BaseParam> extends AbstractProxyTransferService<P> {

    private volatile S3StorageDriver storageDriver;

    protected S3Client s3ClientNew;

    protected S3Presigner s3Presigner;

    protected S3Presigner s3PresignerDownload;

    /**
     * 是否满足分片上传前置条件（包含暴露 ETag 的 CORS 规则）
     */
    protected boolean multipartUploadReady = true;

    Consumer<AwsRequestOverrideConfiguration.Builder> unlimitTimeoutBuilderConsumer = builder -> builder.apiCallTimeout(S3StorageDriver.TRANSFER_TIMEOUT).build();


    /**
     * 默认 S3 获取对象下载链接的方法, 如果指定了域名, 则替换为自定义域名.
     * @return  S3 对象访问地址
     */
    @Override
    public String getDownloadUrl(String pathAndName) {
        if (isProxyDownloadEnabled()) {
            return getProxyDownloadUrl(pathAndName, false);
        }
        String bucketName = param.getBucketName();
        String domain = param.getDomain();

        String fullPath = driver().objectKey(new StoragePath(pathAndName));

        if (BooleanUtils.isNotTrue(param.isPrivate()) && StringUtils.isNotEmpty(domain)) {
            return StringUtils.concat(domain, StringUtils.encodeAllIgnoreSlashes(fullPath));
        }

        int tokenTime = ProxyDownloadUrlUtils.resolveSignatureSeconds(param.getTokenTime());

        GetObjectRequest getObjectRequest = GetObjectRequest.builder()
                .applyMutation(processGeneratePresignedUrlRequest())
                .bucket(bucketName)
                .key(fullPath)
                .build();

        S3Presigner presigner = s3PresignerDownload != null ? s3PresignerDownload : s3Presigner;
        PresignedGetObjectRequest presignedGetObjectRequest = presigner.presignGetObject(GetObjectPresignRequest.builder()
                .getObjectRequest(getObjectRequest)
                .signatureDuration(Duration.ofSeconds(tokenTime))
                .build());
        URL url = presignedGetObjectRequest.url();
        String defaultUrl = url.toExternalForm();
        if (StringUtils.isNotEmpty(domain)) {
            String path = url.getFile();
            if (this instanceof S3ServiceImpl) {
                path = path.replaceFirst(bucketName + "/", "");
            }
            defaultUrl = StringUtils.concat(domain, path);
        }
        return defaultUrl;
    }

    /**
     * 公开空间且配置了下载域名时直链为域名拼接对象 Key；私有空间或未配置域名时为限时预签名地址。
     */
    @Override
    protected boolean isDirectDownloadUrlPermanent() {
        return BooleanUtils.isNotTrue(param.isPrivate()) && StringUtils.isNotEmpty(param.getDomain());
    }

    /**
     * 根据对象 Key 计算下载链接（Key 已含 basePath）。
     */
    public String getDownloadUrlByObjectKey(String objectKey) {
        String normalizedKey = StringUtils.trimStartSlashes(objectKey);
        String basePath = StringUtils.trimSlashes(param.getBasePath());
        if (StringUtils.isNotBlank(basePath) && (normalizedKey.equals(basePath) || normalizedKey.startsWith(basePath + "/"))) {
            normalizedKey = StringUtils.trimStartSlashes(normalizedKey.substring(basePath.length()));
        }
        return getDownloadUrl(normalizedKey);
    }

    public Consumer<GetObjectRequest.Builder> processGeneratePresignedUrlRequest() {
        return builder -> {
        };
    }

    protected S3StorageDriver driver() {
        S3StorageDriver current = storageDriver;
        if (current == null) {
            current = new S3StorageDriver(s3ClientNew, param.getBucketName(), param.getBasePath(), conditionalCreateHeaders());
            storageDriver = current;
        }
        return current;
    }

    @Override
    public List<FileItemResult> fileList(String visibleFolderPath) {
        return listForBrowse(new BrowseDirectory(getCurrentUserBasePath(), visibleFolderPath));
    }

    @Override
    public List<FileItemResult> listForBrowse(BrowseDirectory location) {
        return listObjects(location, shouldGenerateFileDownloadUrl());
    }

    @Override
    public boolean canDeferPresigning() {
        return isProxyDownloadEnabled() ? super.canDeferPresigning() : !isDirectDownloadUrlPermanent();
    }

    @Override
    @FileOperatorCheck(FileOperatorTypeEnum.AVAILABLE)
    public List<FileItemResult> listMetadataForBrowse(BrowseDirectory location) {
        return listObjects(location, false);
    }

    private List<FileItemResult> listObjects(BrowseDirectory location, boolean issueUrls) {
        StoragePath directory = location.getStoragePath();
        List<Entry> entries = driver().list(directory, StorageContextFlag.FOLDERS_ONLY.isActive());
        return toFileList(entries, location.getVisiblePath(), directory, issueUrls);
    }

    @Override
    public FileItemResult getFileItem(String visiblePath) {
        String normalized = StringUtils.trimEndSlashes(visiblePath);
        StoragePath path = toStoragePath(normalized);
        Entry entry = driver().stat(path);
        if (entry == null) {
            return null;
        }
        FileItemResult item = toFileItem(entry, FileUtils.getParentPath(normalized));
        if (normalized.isEmpty()) {
            item.setName("");
        }
        if (entry.type() == FileTypeEnum.FILE) {
            item.setUrl(getDownloadUrl(path.value()));
        }
        return item;
    }

    @Override
    public boolean newFolder(String path, String name) {
        return driver().createDirectory(toStoragePath(StringUtils.concat(path, StringUtils.trimSlashes(name))));
    }

    @Override
    public boolean deleteFile(String path, String name) {
        return driver().delete(toStoragePath(StringUtils.concat(path, name)));
    }

    @Override
    public boolean deleteFolder(String path, String name) {
        return deleteFile(path, name + StringUtils.SLASH);
    }

    @Override
    public boolean renameFile(String path, String name, String newName) {
        return relocate(path, name, path, newName, "重命名");
    }

    private boolean relocate(String path, String name, String targetPath, String targetName, String operation) {
        String accessRoot = getCurrentUserBasePath();
        String visibleSource = StringUtils.concat(path, name);
        StoragePath source = StoragePath.resolve(accessRoot, visibleSource);
        StoragePath target = StoragePath.resolve(accessRoot, StringUtils.concat(targetPath, targetName));
        return relocate(source, target, visibleSource, operation);
    }

    protected boolean relocate(StoragePath source, StoragePath target, String visibleSource, String operation) {
        S3StorageDriver driver = driver();
        if (!driver.copy(source, target)) {
            return false;
        }
        String message = "S3 " + operation + "文件已复制到目标但原文件删除失败, 可能存在重复文件: " + visibleSource;
        boolean deleteSuccess;
        try {
            deleteSuccess = driver.delete(source);
        } catch (BizException e) {
            throw new BizException(e, message);
        } catch (Exception e) {
            throw new BizException(ErrorCode.BIZ_ERROR, message, e);
        }
        if (!deleteSuccess) {
            throw new BizException(ErrorCode.BIZ_ERROR, message);
        }
        return true;
    }

    @Override
    public boolean renameFolder(String path, String name, String newName) {
        throw new BizException(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION);
    }

    @Override
    public String getUploadUrl(String path, String name, Long size) {
        if (param.isEnableProxyUpload()) {
            return super.getProxyUploadUrl(path, name);
        }

        String bucketName = param.getBucketName();
        String contentType = S3StorageDriver.contentType(name);
        String key = driver().objectKey(toStoragePath(StringUtils.concat(path, name)));

        if (!multipartUploadReady) {
            log.info("分片上传前置条件未满足，降级为直传，storageId={}, key={}", storageId, key);
            return buildSingleUploadConfig(bucketName, key, contentType, size);
        }

        CreateMultipartUploadRequest createMultipartUploadRequest = CreateMultipartUploadRequest.builder()
                .bucket(bucketName)
                .key(key)
                .contentType(contentType)
                .build();

        CreateMultipartUploadResponse createMultipartUploadResponse = s3ClientNew.createMultipartUpload(createMultipartUploadRequest);
        boolean failIfExists = UploadConflictStrategyContext.requiresConditionalCreate();

        Long partSize = Math.max(S3MultipartConstants.DEFAULT_PART_SIZE, S3MultipartConstants.MIN_PART_SIZE);
        String token = S3MultipartTokenUtils.generateToken(storageId, bucketName, key,
                createMultipartUploadResponse.uploadId(), partSize, S3MultipartConstants.DEFAULT_TOKEN_EXPIRE_SECONDS,
                failIfExists);

        Map<String, Object> payload = new HashMap<>();
        payload.put("mode", "s3-multipart");
        payload.put("bucket", bucketName);
        payload.put("key", key);
        payload.put("uploadId", createMultipartUploadResponse.uploadId());
        payload.put("partSize", partSize);
        payload.put("token", token);
        payload.put("failIfExists", failIfExists);
        payload.put("expireAt", System.currentTimeMillis() + S3MultipartConstants.DEFAULT_TOKEN_EXPIRE_SECONDS * 1000L);

        return JsonUtil.toJson(payload);
    }



    @Override
    public boolean copyFile(String path, String name, String targetPath, String targetName) {
        String accessRoot = getCurrentUserBasePath();
        return driver().copy(StoragePath.resolve(accessRoot, StringUtils.concat(path, name)),
                StoragePath.resolve(accessRoot, StringUtils.concat(targetPath, targetName)));
    }

    @Override
    public boolean copyFolder(String path, String name, String targetPath, String targetName) {
        throw new BizException(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION);
    }

    @Override
    public boolean moveFile(String path, String name, String targetPath, String targetName) {
        return relocate(path, name, targetPath, targetName, "移动");
    }

    @Override
    public boolean moveFolder(String path, String name, String targetPath, String targetName) {
        throw new BizException(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION);
    }

    protected void setUploadCors() {
        try {
            List<ZFileCORSRule> zFileCORSRuleList = JsonUtil.parseArray(param.getCorsConfigList(), ZFileCORSRule.class);
            if (zFileCORSRuleList == null || zFileCORSRuleList.isEmpty()) {
                multipartUploadReady = false;
                log.warn("未配置 CORS 规则，分片上传将被降级为直传，storageId={}", storageId);
                return;
            }
            multipartUploadReady = enhanceAndCheckCorsRules(zFileCORSRuleList);
            Set<CORSRule> s3CORSRuleList = ZFileCORSRule.toCORSRule(zFileCORSRuleList);
            CORSConfiguration corsConfiguration = CORSConfiguration.builder().corsRules(s3CORSRuleList).build();

            s3ClientNew.putBucketCors(PutBucketCorsRequest.builder()
                    .bucket(param.getBucketName())
                    .corsConfiguration(corsConfiguration)
                    .build());
            log.info("S3 CORS 设置完成，分片上传可用: {}", multipartUploadReady);
        } catch (Exception e) {
            throw new CorsBizException("设置跨域失败, 请检查配置是否正确. 错误信息: " + e.getMessage(), e);
        }
    }


    /**
     * 目标不存在时才允许写入的存储协议头，用于代理上传、直传签名及分片合并。
     */
    protected Map<String, List<String>> conditionalCreateHeaders() {
        return Map.of("If-None-Match", List.of("*"));
    }

    @Override
    public void uploadFile(String pathAndName, InputStream inputStream, Long size) throws Exception {
        driver().write(toStoragePath(pathAndName), inputStream, size, UploadConflictStrategyContext.requiresConditionalCreate());
    }

    @Override
    public ResponseEntity<org.springframework.core.io.Resource> downloadToStream(String pathAndName) throws Exception {
        String bucketName = param.getBucketName();
        String trimStartPath = driver().objectKey(new StoragePath(pathAndName));

        DownloadRequest download = downloadRequest(isEffectiveEnableRange(param.isEnableRange(), true));
        GetObjectRequest request = GetObjectRequest.builder()
                .overrideConfiguration(unlimitTimeoutBuilderConsumer)
                .bucket(bucketName)
                .key(trimStartPath)
                .range(download.rangeHeader())
                .build();

        try (ResponseInputStream<GetObjectResponse> stream = s3ClientNew.getObject(request)) {
            GetObjectResponse response = stream.response();
            long length = response.contentLength() == null ? -1 : response.contentLength();
            writeRemoteFile(stream, FileUtils.getName(pathAndName), download, response.sdkHttpResponse().statusCode(),
                    response.contentRange(), length, stream::abort);
        } catch (NoSuchKeyException e) {
            throw new NotFoundAccessException(ErrorCode.BIZ_FILE_NOT_EXIST, e);
        } catch (S3Exception e) {
            if (e.statusCode() != 416 || download.range() == null) {
                throw e;
            }
            var details = e.awsErrorDetails();
            String contentRange = details == null || details.sdkHttpResponse() == null ? null
                    : details.sdkHttpResponse().firstMatchingHeader(HttpHeaders.CONTENT_RANGE).orElse(null);
            // 部分 MinIO 版本的 416 不带对象总长，仅此时补查。补查失败仍保留原始 416。
            if (StringUtils.isBlank(contentRange)) {
                try {
                    Long size = s3ClientNew.headObject(HeadObjectRequest.builder().bucket(bucketName).key(trimStartPath).build())
                            .contentLength();
                    if (size != null && size >= 0) {
                        contentRange = "bytes */" + size;
                    }
                } catch (SdkException failure) {
                    log.debug("S3 越界响应补查对象大小失败，异常类型: {}", failure.getClass().getSimpleName());
                }
            }
            rangeNotSatisfiable(contentRange);
        }
        return null;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void consumeDownloadStream(String pathAndName, DownloadStreamConsumer consumer) throws Exception {
        String trimStartPath = driver().objectKey(new StoragePath(pathAndName));
        GetObjectRequest request = GetObjectRequest.builder()
                .overrideConfiguration(unlimitTimeoutBuilderConsumer)
                .bucket(param.getBucketName())
                .key(trimStartPath)
                .build();
        try (ResponseInputStream<GetObjectResponse> inputStream = s3ClientNew.getObject(request)) {
            var body = BoundedInputStream.builder().setInputStream(inputStream).setPropagateClose(false).get();
            boolean fullyConsumed = false;
            try {
                consumer.accept(body);
                Long length = inputStream.response().contentLength();
                fullyConsumed = length == null || length < 0 ? body.read() == -1 : body.getCount() == length;
            } finally {
                // Apache HTTP 会在 close 时读完剩余字节以复用连接，提前退出时必须先断开。
                if (!fullyConsumed) {
                    inputStream.abort();
                }
            }
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public RangeReader openRangeReader(String pathAndName) {
        String trimStartPath = driver().objectKey(new StoragePath(pathAndName));
        return new RangeReader() {

            @Override
            public int read(long position, byte[] buffer, int offset, int length) throws IOException {
                if (length == 0) {
                    return 0;
                }
                GetObjectRequest request = GetObjectRequest.builder()
                        .overrideConfiguration(unlimitTimeoutBuilderConsumer)
                        .bucket(param.getBucketName())
                        .key(trimStartPath)
                        .range(rangeHeaderValue(position, length))
                        .build();
                try (ResponseInputStream<GetObjectResponse> inputStream = s3ClientNew.getObject(request)) {
                    GetObjectResponse response = inputStream.response();
                    try {
                        return readRangeResponse(response.sdkHttpResponse().statusCode(), response.contentRange(),
                                inputStream, position, buffer, offset, length);
                    } catch (RangeReadUnsupportedException e) {
                        // 关闭未读完的流会读完剩余内容以复用连接，服务端忽略 Range 时那是整个文件，因此先断开连接
                        inputStream.abort();
                        throw e;
                    }
                } catch (S3Exception e) {
                    if (e.statusCode() == 416) {
                        return -1;
                    }
                    throw new IOException("按区间读取对象失败: " + e.getMessage(), e);
                }
            }

            @Override
            public void close() {
            }

        };
    }

    /**
     * 生成包含文件 MIME 类型的分片预签名请求。
     *
     * @param   payload
     *      上传会话载荷
     * @param   partNumber
     *      分片序号
     * @param   contentLength
     *      分片字节数
     * @return  包含 URL 和签名请求头的预签名结果
     */
    public PresignedUploadPartRequest signPart(S3MultipartTokenPayload payload, int partNumber, Long contentLength) {
        String contentType = S3StorageDriver.contentType(FileUtils.getName(payload.getKey()));
        UploadPartRequest.Builder builder = UploadPartRequest.builder()
                .bucket(payload.getBucket())
                .key(payload.getKey())
                .uploadId(payload.getUploadId())
                .partNumber(partNumber)
                // 分片与初始化使用同一 MIME 规则，显式发送的 Content-Type 必须参与签名。
                .overrideConfiguration(config -> config.putHeader(HttpHeaders.CONTENT_TYPE, contentType));
        if (contentLength != null) {
            builder.contentLength(contentLength);
        }

        UploadPartPresignRequest presignRequest = UploadPartPresignRequest.builder()
                .uploadPartRequest(builder.build())
                .signatureDuration(Duration.ofSeconds(S3MultipartConstants.DEFAULT_TOKEN_EXPIRE_SECONDS))
                .build();

        return s3Presigner.presignUploadPart(presignRequest);
    }

    public List<CompletedPart> listUploadedParts(S3MultipartTokenPayload payload) {
        ListPartsResponse listPartsResponse = s3ClientNew.listParts(ListPartsRequest.builder()
                .bucket(payload.getBucket())
                .key(payload.getKey())
                .uploadId(payload.getUploadId())
                .build());

        List<CompletedPart> parts = new ArrayList<>();
        for (Part part : listPartsResponse.parts()) {
            parts.add(CompletedPart.builder()
                    .partNumber(part.partNumber())
                    .eTag(part.eTag())
                    .build());
        }
        parts.sort(Comparator.comparingInt(CompletedPart::partNumber));
        return parts;
    }

    public void completeMultipartUpload(S3MultipartTokenPayload payload, List<CompletedPart> completedParts) {
        CompletedMultipartUpload completedMultipartUpload = CompletedMultipartUpload.builder()
                .parts(completedParts)
                .build();
        CompleteMultipartUploadRequest.Builder completeBuilder = CompleteMultipartUploadRequest.builder()
                .bucket(payload.getBucket())
                .key(payload.getKey())
                .uploadId(payload.getUploadId())
                .multipartUpload(completedMultipartUpload);
        if (Boolean.TRUE.equals(payload.getFailIfExists())) {
            completeBuilder.overrideConfiguration(config -> config.headers(conditionalCreateHeaders()));
        }
        s3ClientNew.completeMultipartUpload(completeBuilder.build());
    }

    public void abortMultipartUpload(S3MultipartTokenPayload payload) {
        s3ClientNew.abortMultipartUpload(AbortMultipartUploadRequest.builder()
                .bucket(payload.getBucket())
                .key(payload.getKey())
                .uploadId(payload.getUploadId())
                .build());
    }

    /**
     * 创建存储源客户端与 S3 编辑期辅助接口共用的 S3 客户端构建器：API 调用超时为存储源默认连接超时，
     * 并为 PutBucketCors 补充 Content-MD5。
     *
     * @param   httpClientBuilder
     *          已按出站代理配置的 HTTP 客户端构建器
     * @param   extraInterceptors
     *          按调用场景附加的执行拦截器
     * @return  未设置接入点、区域与凭证的客户端构建器
     */
    public static S3ClientBuilder s3ClientBuilder(SdkHttpClient.Builder<?> httpClientBuilder, ExecutionInterceptor... extraInterceptors) {
        ClientOverrideConfiguration.Builder configuration = ClientOverrideConfiguration.builder()
                .apiCallTimeout(Duration.ofSeconds(StorageSourceConnectionProperties.DEFAULT_CONNECTION_TIMEOUT_SECONDS))
                // SDK 2.30+ 默认改用 flexible checksum(CRC32), 不再为 PutBucketCors 发送 Content-MD5,
                // 而腾讯云 COS / 七牛 KODO 等 S3 兼容存储强制要求该头, 故为所有 S3 client 统一补充
                .addExecutionInterceptor(new S3PutBucketCorsContentMd5Interceptor());
        for (ExecutionInterceptor interceptor : extraInterceptors) {
            configuration.addExecutionInterceptor(interceptor);
        }
        return S3Client.builder()
                .httpClientBuilder(httpClientBuilder)
                .overrideConfiguration(configuration.build());
    }

    protected String resolveEndpointWithScheme() {
        String endPoint = param.getEndPoint();
        String endPointScheme = param.getEndPointScheme();
        if (!UrlUtils.hasScheme(endPoint) && StringUtils.isNotBlank(endPointScheme)) {
            return endPointScheme + "://" + endPoint;
        }
        return endPoint;
    }

    private static final Pattern IPV4_ENDPOINT = Pattern.compile("^(?:[a-zA-Z][a-zA-Z0-9+.-]*://)?\\d{1,3}(?:\\.\\d{1,3}){3}(?::\\d+)?(?:/.*)?$");

    /**
     * 未配置区域时，缤纷云使用 cn-east-1，其他接入点按域名的第二段推断区域（如 s3.cn-north-1.amazonaws.com 得到 cn-north-1）。
     * IPv4 接入点的第二段是地址数字而不是区域，无点号的主机名也没有可取的段，这两类返回 null。
     *
     * @param   endPoint
     *          含协议的 S3 接入点
     * @return  推断出的区域，无法推断时为 null
     */
    public static String deriveRegionFromEndpoint(String endPoint) {
        if (StringUtils.isEmpty(endPoint) || IPV4_ENDPOINT.matcher(endPoint).matches()) {
            return null;
        }
        if (BitifulMove.matches(endPoint)) {
            return "cn-east-1";
        }
        String[] parts = endPoint.split("\\.");
        return parts.length > 1 ? parts[1] : null;
    }

    protected StaticCredentialsProvider createCredentialsProvider() {
        return StaticCredentialsProvider.create(
                AwsBasicCredentials.create(param.getAccessKey(), param.getSecretKey()));
    }

    /**
     * 按存储源出站代理配置创建 S3 HTTP 客户端构建器，HTTP 客户端生命周期由 S3Client 管理。
     *
     * @return  代理感知的 SDK HTTP 客户端构建器, 不会为 null
     */
    protected SdkHttpClient.Builder<?> buildProxyAwareHttpClientBuilder() {
        return S3ProxyHttpClients.builder(resolveProxyConfig(param.getProxyId()));
    }

    /**
     * 用存储源接入点与 AccessKey、SecretKey 创建 S3 客户端和签名器。
     *
     * @param   region
     *          签名区域
     * @param   pathStyle
     *          是否以路径风格访问存储桶
     */
    protected void initS3Clients(Region region, boolean pathStyle) {
        URI endpointOverride = URI.create(resolveEndpointWithScheme());
        StaticCredentialsProvider credentialsProvider = createCredentialsProvider();
        s3ClientNew = buildS3Client(endpointOverride, region, credentialsProvider, pathStyle);
        s3Presigner = buildS3Presigner(endpointOverride, region, credentialsProvider, pathStyle);
    }

    /**
     * 创建下载专用签名器：配置了域名时以域名作为签名主机，使签名与对外的下载地址一致；未配置时使用接入点。
     *
     * @param   region
     *          签名区域
     * @param   pathStyle
     *          是否以路径风格访问存储桶
     */
    protected void initDomainDownloadPresigner(Region region, boolean pathStyle) {
        String domain = param.getDomain();
        URI downloadEndpoint = URI.create(StringUtils.isBlank(domain) ? resolveEndpointWithScheme() : domain);
        s3PresignerDownload = buildS3Presigner(downloadEndpoint, region, createCredentialsProvider(), pathStyle);
    }

    protected S3Client buildS3Client(URI endpointOverride, Region region, AwsCredentialsProvider credentialsProvider) {
        return buildS3Client(endpointOverride, region, credentialsProvider, false);
    }

    protected S3Client buildS3Client(URI endpointOverride, Region region, AwsCredentialsProvider credentialsProvider, boolean forcePathStyle) {
        return s3ClientBuilder(buildProxyAwareHttpClientBuilder())
                .forcePathStyle(forcePathStyle)
                .region(region)
                .endpointOverride(endpointOverride)
                .credentialsProvider(credentialsProvider)
                .serviceConfiguration(S3Configuration.builder()
                        .chunkedEncodingEnabled(param.isChunkedEncodingEnabled())
                        .build())
                .build();
    }

    protected S3Presigner buildS3Presigner(URI endpointOverride, Region region, AwsCredentialsProvider credentialsProvider) {
        return buildS3Presigner(endpointOverride, region, credentialsProvider, false);
    }

    protected S3Presigner buildS3Presigner(URI endpointOverride, Region region, AwsCredentialsProvider credentialsProvider, boolean pathStyleAccessEnabled) {
        S3Presigner.Builder builder = S3Presigner.builder()
                .region(region)
                .endpointOverride(endpointOverride)
                .credentialsProvider(credentialsProvider);
        if (pathStyleAccessEnabled) {
            builder.serviceConfiguration(S3Configuration.builder()
                    .pathStyleAccessEnabled(true)
                    .build());
        }
        return builder.build();
    }

    @Override
    public StorageSourceMetadata getStorageSourceMetadata() {
        StorageSourceMetadata storageSourceMetadata = new StorageSourceMetadata();
        if (param.isEnableProxyUpload()) {
            storageSourceMetadata.setUploadType(StorageSourceMetadata.UploadType.PROXY);
            storageSourceMetadata.setResumableUpload(true);
        } else {
            storageSourceMetadata.setUploadType(StorageSourceMetadata.UploadType.S3);
            storageSourceMetadata.setResumableUpload(multipartUploadReady);
        }
        storageSourceMetadata.setSupportRenameFolder(false);
        storageSourceMetadata.setSupportMoveFolder(false);
        storageSourceMetadata.setSupportCopyFolder(false);
        storageSourceMetadata.setSupportDeleteNotEmptyFolder(false);
        storageSourceMetadata.setNeedCreateFolderBeforeUpload(false);
        return storageSourceMetadata;
    }

    /**
     * 补齐暴露头并校验是否满足分片上传前置条件（需要 PUT、Origin、ETag 暴露）。
     */
    private boolean enhanceAndCheckCorsRules(List<ZFileCORSRule> corsRules) {
        boolean ready = false;
        for (ZFileCORSRule corsRule : corsRules) {
            List<String> exposedHeaders = corsRule.getExposedHeaders();
            if (exposedHeaders == null) {
                exposedHeaders = new ArrayList<>();
                corsRule.setExposedHeaders(exposedHeaders);
            }
            boolean hasETag = exposedHeaders.stream().anyMatch(h -> "etag".equalsIgnoreCase(h));
            if (!hasETag) {
                exposedHeaders.add("ETag");
            }

            // 浏览器直传需要允许存储源使用的条件写入头。
            List<String> allowedHeaders = corsRule.getAllowedHeaders();
            if (allowedHeaders == null) {
                allowedHeaders = new ArrayList<>();
                corsRule.setAllowedHeaders(allowedHeaders);
            }
            if (!allowedHeaders.contains("*")) {
                for (String header : conditionalCreateHeaders().keySet()) {
                    if (allowedHeaders.stream().noneMatch(header::equalsIgnoreCase)) {
                        allowedHeaders.add(header);
                    }
                }
            }

            boolean allowPut = corsRule.getAllowedMethods() != null && corsRule.getAllowedMethods()
                    .stream().anyMatch(m -> "PUT".equalsIgnoreCase(m));
            boolean allowOrigin = corsRule.getAllowedOrigins() != null && !corsRule.getAllowedOrigins().isEmpty();
            boolean exposeEtag = corsRule.getExposedHeaders() != null && corsRule.getExposedHeaders()
                    .stream().anyMatch(h -> "etag".equalsIgnoreCase(h));

            if (allowPut && allowOrigin && exposeEtag) {
                ready = true;
            }
        }
        return ready;
    }

    /**
     * 构造直传（非分片）上传配置，便于前端降级为单请求上传。
     */
    private String buildSingleUploadConfig(String bucketName, String key, String contentType, Long size) {
        PutObjectRequest.Builder builder = PutObjectRequest.builder()
                .bucket(bucketName)
                .key(key)
                .contentType(contentType);
        if (size != null) {
            builder.contentLength(size);
        }
        boolean failIfExists = UploadConflictStrategyContext.requiresConditionalCreate();
        if (failIfExists) {
            builder.overrideConfiguration(config -> config.headers(conditionalCreateHeaders()));
        }

        PresignedPutObjectRequest presignedPutObjectRequest = s3Presigner.presignPutObject(PutObjectPresignRequest.builder()
                .putObjectRequest(builder.build())
                .signatureDuration(Duration.ofSeconds(S3MultipartConstants.DEFAULT_TOKEN_EXPIRE_SECONDS))
                .build());

        Map<String, String> headers = new HashMap<>();
        // 浏览器自动管理 Host 和 Content-Length，其余签名头必须与预签名请求一致。
        presignedPutObjectRequest.signedHeaders().forEach((header, values) -> {
            if (!"host".equalsIgnoreCase(header) && !"content-length".equalsIgnoreCase(header)) {
                headers.put(header, String.join(",", values));
            }
        });

        Map<String, Object> payload = new HashMap<>();
        payload.put("mode", "s3-single");
        payload.put("uploadUrl", presignedPutObjectRequest.url().toExternalForm());
        payload.put("headers", headers);
        if (failIfExists) {
            payload.put("failIfExists", true);
        }
        payload.put("expireAt", System.currentTimeMillis() + S3MultipartConstants.DEFAULT_TOKEN_EXPIRE_SECONDS * 1000L);
        return JsonUtil.toJson(payload);
    }

    @Override
    public void destroy() {
        if (this.s3ClientNew != null) {
            this.s3ClientNew.close();
        }
        if (this.s3Presigner != null) {
            this.s3Presigner.close();
        }
        if (this.s3PresignerDownload != null) {
            this.s3PresignerDownload.close();
        }
    }

}