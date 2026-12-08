package im.zhaojun.zfile.module.storage.support;

import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.interceptor.Context;
import software.amazon.awssdk.core.interceptor.ExecutionAttributes;
import software.amazon.awssdk.core.interceptor.ExecutionInterceptor;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.SdkHttpRequest;
import software.amazon.awssdk.services.s3.model.PutBucketCorsRequest;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.Optional;

/**
 * 为 PutBucketCors 请求补充 Content-MD5，兼容要求该请求头的 S3 服务；仅处理 CORS 配置请求。
 *
 * @author zhaojun
 */
public class S3PutBucketCorsContentMd5Interceptor implements ExecutionInterceptor {

    private static final String CONTENT_MD5_HEADER = "Content-MD5";

    @Override
    public SdkHttpRequest modifyHttpRequest(Context.ModifyHttpRequest context,
                                            ExecutionAttributes executionAttributes) {
        if (!(context.request() instanceof PutBucketCorsRequest)
                || context.httpRequest().firstMatchingHeader(CONTENT_MD5_HEADER).isPresent()) {
            return context.httpRequest();
        }

        Optional<RequestBody> requestBody = context.requestBody();
        if (requestBody.isEmpty()) {
            return context.httpRequest();
        }

        return context.httpRequest().toBuilder()
                .putHeader(CONTENT_MD5_HEADER, calculateContentMd5(requestBody.get()))
                .build();
    }

    /**
     * 按请求体内容计算 Base64 编码的 MD5 摘要.
     *
     * @param   requestBody
     *          PutBucketCors 请求体
     * @return  Base64 编码的 Content-MD5 值
     */
    private String calculateContentMd5(RequestBody requestBody) {
        try (InputStream inputStream = requestBody.contentStreamProvider().newStream()) {
            MessageDigest messageDigest = MessageDigest.getInstance("MD5");
            byte[] buffer = new byte[8192];
            int length;
            while ((length = inputStream.read(buffer)) != -1) {
                messageDigest.update(buffer, 0, length);
            }
            return Base64.getEncoder().encodeToString(messageDigest.digest());
        } catch (IOException | NoSuchAlgorithmException e) {
            throw SdkClientException.create("计算 S3 PutBucketCors 请求 Content-MD5 失败", e);
        }
    }

}