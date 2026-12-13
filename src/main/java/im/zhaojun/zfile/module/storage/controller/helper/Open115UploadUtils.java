package im.zhaojun.zfile.module.storage.controller.helper;

import cn.hutool.core.codec.Base64;
import com.fasterxml.jackson.annotation.JsonProperty;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.util.RateLimiter;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.storage.support.Open115ApiClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpMethod;
import software.amazon.awssdk.auth.credentials.AwsSessionCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.interceptor.Context;
import software.amazon.awssdk.core.interceptor.ExecutionAttributes;
import software.amazon.awssdk.core.interceptor.ExecutionInterceptor;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.SdkHttpRequest;
import software.amazon.awssdk.http.apache.ApacheHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.endpoints.S3EndpointProvider;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.File;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.io.UncheckedIOException;
import java.lang.ref.WeakReference;
import java.net.URI;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.regex.Pattern;

@Slf4j
public class Open115UploadUtils {

    private static final String BASE_URL = "https://proapi.115.com";

    private static final String INIT_UPLOAD_PATH = "/open/upload/init";

    private static final String GET_TOKEN_PATH = "/open/upload/get_token";

    private static final Pattern OSS_SERVICE_HOST = Pattern.compile("oss(?:-[a-z0-9-]+)?\\.aliyuncs\\.com", Pattern.CASE_INSENSITIVE);

    private static final Integer FAST_UPLOAD_STATUS = 2;

    private static final Integer NORMAL_UPLOAD_STATUS = 1;

    /**
     * 二次验证最多重新提交的轮数。每轮 115 都会换新的 sign_key 与字节范围，正常流程只需 1 到 2 轮，
     * 服务端持续返回 status=7、code=701 时在此处终止，避免无限重复请求。
     */
    private static final int MAX_SIGN_CHALLENGE_ROUNDS = 4;

    private static final Map<String, WeakReference<AccountBudget>> ACCOUNT_BUDGETS = new WeakHashMap<>();

    private final Open115ApiClient api;

    private final Function<URI, S3ClientBuilder> clientBuilder;

    private UploadTokenResponse.Data credentials;

    private String credentialToken;

    private AccountBudget budget;

    public Open115UploadUtils(Open115ApiClient api) {
        this(api, Open115UploadUtils::ossClientBuilder);
    }

    Open115UploadUtils(Open115ApiClient api, Function<URI, S3ClientBuilder> clientBuilder) {
        this.api = api;
        this.clientBuilder = clientBuilder;
    }

    static S3ClientBuilder ossClientBuilder(URI endpoint) {
        // 显式指定同步 HTTP 实现，避免依赖 SDK 的服务发现。
        return S3Client.builder().endpointOverride(endpoint).httpClientBuilder(ApacheHttpClient.builder());
    }

    /**
     * 上传文件到 115，自动适应秒传，非秒传场景.
     *
     * @param   file
     *          要上传的文件
     *
     * @param   targetDirId
     *          目标文件夹 ID，0 代表根目录
     *
     * @return  文件上传成功后返回的 pick_code，如果是秒传则返回对应的 pick_code。
     */
    public String uploadFile(File file, String fileName, String targetDirId) throws Exception {
        InitUploadResponse initResponse = initUploadWithAuthHandling(file, fileName, targetDirId);
        InitUploadResponse.Data initData = initResponse.getData();

        if (initData.status == FAST_UPLOAD_STATUS) {
            log.info("文件 {} 秒传成功", fileName);
            return initData.pickCode;
        }

        if (initData.status == NORMAL_UPLOAD_STATUS) {
            if (initData.bucket == null || initData.bucket.isBlank() || initData.object == null
                    || initData.object.isEmpty() || "/".equals(initData.object)) {
                throw new SystemException("115 普通上传初始化响应缺少有效的 bucket 或 object");
            }
            log.info("文件 {} 需要正常上传", fileName);
            UploadSession session = uploadSession(api.currentAccessToken());
            uploadToObjectStorage(file, initData, session);
            log.info("文件 {} 上传到对象存储成功...", fileName);
            return initData.pickCode;
        }

        throw new Exception("上传初始化后出现未处理的上传状态: " + initData.status);
    }

    /**
     * 调用初始化接口，并内置了二次验证的处理逻辑。
     */
    private InitUploadResponse initUploadWithAuthHandling(File file, String fileName, String targetDirId) throws Exception {
        String fileSha1 = calculateSha1(file, 0, file.length());
        String target = "U_1_" + targetDirId;

        String signKey = null;
        String signVal = null;

        for (int round = 0; ; round++) {
            Map<String, Object> formMap = new HashMap<>();
            formMap.put("file_name", fileName);
            formMap.put("file_size", file.length());
            formMap.put("target", target);
            formMap.put("fileid", fileSha1);

            if (signKey != null && signVal != null) {
                formMap.put("sign_key", signKey);
                formMap.put("sign_val", signVal);
            }

            ObjectNode response = api.request(BASE_URL + INIT_UPLOAD_PATH, HttpMethod.POST, formMap, null);
            InitUploadResponse initResponse = JsonUtil.convertValue(response, InitUploadResponse.class);

            InitUploadResponse.Data data = initResponse.getData();
            if (data.status == 7 && data.code == 701) {
                if (round >= MAX_SIGN_CHALLENGE_ROUNDS) {
                    throw new SystemException("115 上传二次验证连续 " + MAX_SIGN_CHALLENGE_ROUNDS + " 轮仍未通过，文件: " + fileName);
                }
                signKey = data.signKey;

                String[] range = data.signCheck.split("-");
                long start = Long.parseLong(range[0]);
                long end = Long.parseLong(range[1]);
                signVal = calculateSha1(file, start, (end - start + 1));
                continue;
            }

            return initResponse;
        }
    }

    /**
     * 直传文件到 open115 提供的对象存储。
     */
    private void uploadToObjectStorage(File file, InitUploadResponse.Data initData, UploadSession session) throws Exception {
        CallbackInfo callbackInfo = initData.getCallback();
        UploadTokenResponse.Data tokenData = session.credentials();
        String taskEndpoint = initData.endpoint == null ? tokenData.endpoint : initData.endpoint;
        if (taskEndpoint == null || taskEndpoint.isBlank()) {
            throw new SystemException("115 上传响应缺少 endpoint");
        }
        URI endpoint = URI.create(taskEndpoint);
        if (!"https".equalsIgnoreCase(endpoint.getScheme()) || endpoint.getHost() == null
                || endpoint.getHost().contains(":") || endpoint.getHost().matches("[0-9.]+")
                || endpoint.getUserInfo() != null || endpoint.getQuery() != null || endpoint.getFragment() != null
                || !(endpoint.getPath().isEmpty() || "/".equals(endpoint.getPath()))) {
            throw new SystemException("115 上传响应中的 endpoint 必须为完整 HTTPS 域名");
        }
        // OSS 区域域名由 SDK 加上桶子域名；115 上传域名及已含桶名的 OSS 域名直接使用。
        boolean bucketBound = !OSS_SERVICE_HOST.matcher(endpoint.getHost()).matches();
        S3ClientBuilder builder = clientBuilder.apply(endpoint);
        if (bucketBound) {
            S3EndpointProvider provider = S3EndpointProvider.defaultProvider();
            builder.endpointProvider(params -> provider.resolveEndpoint(params.toBuilder().bucket(null).build()));
        }
        try (S3Client s3Client = builder
                .region(Region.of("auto"))
                .credentialsProvider(StaticCredentialsProvider.create(AwsSessionCredentials.create(tokenData.accessKeyId, tokenData.accessKeySecret, tokenData.securityToken)))
                .serviceConfiguration(S3Configuration.builder()
                        .chunkedEncodingEnabled(false)
                        .build())
                .overrideConfiguration(c -> c.addExecutionInterceptor(new OssHeaderInterceptor()))
                .build()) {

            Map<String, String> metadata = new HashMap<>();
            metadata.put("x-oss-callback", Base64.encode(callbackInfo.callback));
            metadata.put("x-oss-callback-var", Base64.encode(callbackInfo.callbackVar));
            PutObjectRequest.Builder putObjectRequest = PutObjectRequest.builder()
                    .bucket(initData.bucket)
                    .key(initData.object)
                    .metadata(metadata);
            AccountBudget account = session.budget();
            long rate = account == null ? 0 : account.rate;
            if (rate > 0) {
                putObjectRequest.overrideConfiguration(c -> c.putHeader("x-oss-traffic-limit", Long.toString(rate * 8)));
            }
            RequestBody body = account == null ? RequestBody.fromFile(file) : RequestBody.fromContentProvider(
                    () -> account.open(file), file.length(), "application/octet-stream");
            s3Client.putObject(putObjectRequest.build(), body);
        }
    }

    private synchronized UploadSession uploadSession(String accessToken) {
        if (credentials != null && accessToken.equals(credentialToken) && Instant.now().plusSeconds(30).isBefore(
                Instant.parse(credentials.expiration))) {
            return new UploadSession(credentials, budget);
        }
        ObjectNode response = api.request(BASE_URL + GET_TOKEN_PATH, HttpMethod.GET, Map.of(), null);
        UploadTokenResponse.Data next = JsonUtil.convertValue(response.get("data"), UploadTokenResponse.Data.class);
        if (next == null || next.expiration == null) {
            throw new SystemException("115 上传凭证缺少 Expiration");
        }
        if (!Instant.parse(next.expiration).isAfter(Instant.now())) {
            throw new SystemException("115 上传凭证已到期");
        }
        AccountBudget nextBudget = null;
        if (next.transferConfig != null || budget != null) {
            long rate = next.transferConfig == null ? 0 : next.transferConfig.bytesPerSecond();
            String account = api.request(BASE_URL + "/open/user/info", HttpMethod.GET, Map.of(), null)
                    .path("data").path("user_id").asText("");
            if (account.isBlank()) {
                throw new SystemException("115 用户信息缺少 user_id，无法应用账号上传速率");
            }
            nextBudget = accountBudget(account, rate);
        }
        credentials = next;
        credentialToken = accessToken;
        budget = nextBudget;
        return new UploadSession(next, nextBudget);
    }

    private record UploadSession(UploadTokenResponse.Data credentials, AccountBudget budget) {

    }

    private static synchronized AccountBudget accountBudget(String account, long rate) {
        WeakReference<AccountBudget> ref = ACCOUNT_BUDGETS.get(account);
        AccountBudget shared = ref == null ? null : ref.get();
        if (shared == null) {
            shared = new AccountBudget(account);
            ACCOUNT_BUDGETS.put(shared.account, new WeakReference<>(shared));
        }
        if (rate > 0) {
            shared.limiter.setRate(rate);
        }
        shared.rate = rate;
        return shared;
    }

    private static class AccountBudget {

        // 凭证或上传任务存续期间保留账号键，使并发任务持续使用同一个限流器。
        private final String account;

        private final RateLimiter limiter = RateLimiter.create(1);

        private volatile long rate;

        AccountBudget(String account) {
            this.account = account;
        }

        InputStream open(File file) {
            try {
                return new FilterInputStream(Files.newInputStream(file.toPath())) {

                    @Override
                    public int read(byte[] buffer, int offset, int length) throws IOException {
                        int n = super.read(buffer, offset, Math.min(length, 64 * 1024));
                        if (n > 0 && rate > 0) {
                            limiter.acquire(n);
                        }
                        return n;
                    }

                    @Override
                    public int read() throws IOException {
                        int b = super.read();
                        if (b >= 0 && rate > 0) {
                            limiter.acquire();
                        }
                        return b;
                    }

                };
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

    }

    /**
     * SHA-1 计算工具方法，支持全文件或文件局部范围计算。
     *
     * @param   file   文件对象
     * @param   offset 开始位置
     * @param   length 要计算的长度
     * @return  大写的 SHA-1 字符串
     */
    private static String calculateSha1(File file, long offset, long length) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-1");
        } catch (NoSuchAlgorithmException e) {
            throw new SystemException(e);
        }
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            raf.seek(offset);
            byte[] buffer = new byte[8192];
            int bytesRead;
            long remaining = length;
            while (remaining > 0 && (bytesRead = raf.read(buffer, 0, (int) Math.min(buffer.length, remaining))) != -1) {
                digest.update(buffer, 0, bytesRead);
                remaining -= bytesRead;
            }
        }
        byte[] bytes = digest.digest();
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString().toUpperCase();
    }

    public static class InitUploadResponse {

        public boolean state;

        public String message;

        public int code;

        public Object data;

        public InitUploadResponse.Data getData() {
            if (data != null) {
                return JsonUtil.convertValue(data, InitUploadResponse.Data.class);
            }
            return null;
        }

        public static class Data {

            public int status;

            public int code;

            @JsonProperty("pick_code")
            public String pickCode;

            public String endpoint;

            public String bucket;

            public String object;

            // status=1 时为对象(CallbackInfo)，其他状态为数组，故用 Object 接收并在 getCallback 中转换
            public Object callback;

            @JsonProperty("sign_key")
            public String signKey;

            @JsonProperty("sign_check")
            public String signCheck;

            @JsonProperty("file_id")
            public String fileId;

            public CallbackInfo getCallback() {
                if (callback != null) {
                    return JsonUtil.convertValue(callback, CallbackInfo.class);
                }
                return null;
            }

        }

    }

    public static class CallbackInfo {

        public String callback;

        @JsonProperty("callback_var")
        public String callbackVar;

    }

    public static class UploadTokenResponse {

        public boolean state;

        public String message;

        public int code;

        public Object data;

        public UploadTokenResponse.Data getData() {
            if (data != null) {
                return JsonUtil.convertValue(data, UploadTokenResponse.Data.class);
            }
            return null;
        }

        public static class Data {

            public String endpoint;

            @JsonProperty("AccessKeyId")
            public String accessKeyId;

            @JsonProperty("AccessKeySecret")
            public String accessKeySecret;

            @JsonProperty("SecurityToken")
            public String securityToken;

            @JsonProperty("transfer_config")
            public TransferConfig transferConfig;

            @JsonProperty("Expiration")
            public String expiration;

        }

    }

    public record TransferConfig(long rate, String unit) {

        long bytesPerSecond() {
            if (!"bytes_per_second".equals(unit) || rate != 0 && (rate < 102400 || rate > 104857600)) {
                throw new SystemException("115 上传凭证的 transfer_config 无效");
            }
            return rate;
        }

    }

    /** 在签名前设置 OSS 回调头。 */
    static class OssHeaderInterceptor implements ExecutionInterceptor {

        @Override
        public SdkHttpRequest modifyHttpRequest(Context.ModifyHttpRequest context, ExecutionAttributes executionAttributes) {
            SdkHttpRequest request = context.httpRequest();
            SdkHttpRequest.Builder builder = request.toBuilder();
            for (String header : List.of("x-oss-callback", "x-oss-callback-var")) {
                String metadataHeader = "x-amz-meta-" + header;
                request.firstMatchingHeader(metadataHeader).ifPresent(value -> {
                    builder.putHeader(header, value);
                    builder.removeHeader(metadataHeader);
                });
            }
            return builder.build();
        }

    }

}