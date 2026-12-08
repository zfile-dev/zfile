package im.zhaojun.zfile.module.storage.support;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.core.interceptor.Context;
import software.amazon.awssdk.core.interceptor.ExecutionAttributes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.SdkHttpMethod;
import software.amazon.awssdk.http.SdkHttpRequest;
import software.amazon.awssdk.services.s3.model.PutBucketCorsRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@link S3PutBucketCorsContentMd5Interceptor} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("S3PutBucketCorsContentMd5Interceptor 单元测试")
class S3PutBucketCorsContentMd5InterceptorTest {

    private static final String CONTENT_MD5_HEADER = "Content-MD5";

    private final S3PutBucketCorsContentMd5Interceptor interceptor = new S3PutBucketCorsContentMd5Interceptor();

    private static SdkHttpRequest putRequest() {
        return SdkHttpRequest.builder()
                .method(SdkHttpMethod.PUT)
                .uri(URI.create("https://bucket.cos.ap-guangzhou.myqcloud.com/?cors"))
                .build();
    }

    private static String base64Md5(String body) throws Exception {
        MessageDigest messageDigest = MessageDigest.getInstance("MD5");
        return Base64.getEncoder().encodeToString(messageDigest.digest(body.getBytes(StandardCharsets.UTF_8)));
    }

    @Nested
    @DisplayName("modifyHttpRequest 补充 Content-MD5")
    class ModifyHttpRequest {

        @Test
        @DisplayName("PutBucketCors 且无 Content-MD5 时按请求体补上正确摘要")
        void modifyHttpRequest_putBucketCorsWithoutMd5_addsCorrectMd5() throws Exception {
            String body = "<CORSConfiguration><CORSRule><AllowedMethod>PUT</AllowedMethod></CORSRule></CORSConfiguration>";
            SdkHttpRequest httpRequest = putRequest();

            Context.ModifyHttpRequest context = mock(Context.ModifyHttpRequest.class);
            when(context.request()).thenReturn(PutBucketCorsRequest.builder().bucket("b").build());
            when(context.httpRequest()).thenReturn(httpRequest);
            when(context.requestBody()).thenReturn(Optional.of(RequestBody.fromString(body, StandardCharsets.UTF_8)));

            SdkHttpRequest result = interceptor.modifyHttpRequest(context, mock(ExecutionAttributes.class));

            assertEquals(base64Md5(body), result.firstMatchingHeader(CONTENT_MD5_HEADER).orElse(null));
        }

        @Test
        @DisplayName("PutBucketCors 已带 Content-MD5 时不覆盖、原样返回")
        void modifyHttpRequest_existingMd5_notOverwritten() {
            SdkHttpRequest httpRequest = putRequest().toBuilder()
                    .putHeader(CONTENT_MD5_HEADER, "preset==").build();

            Context.ModifyHttpRequest context = mock(Context.ModifyHttpRequest.class);
            when(context.request()).thenReturn(PutBucketCorsRequest.builder().bucket("b").build());
            when(context.httpRequest()).thenReturn(httpRequest);

            SdkHttpRequest result = interceptor.modifyHttpRequest(context, mock(ExecutionAttributes.class));

            assertSame(httpRequest, result);
            assertEquals("preset==", result.firstMatchingHeader(CONTENT_MD5_HEADER).orElse(null));
        }

        @Test
        @DisplayName("非 PutBucketCors 请求不做任何处理")
        void modifyHttpRequest_nonCorsRequest_unchanged() {
            SdkHttpRequest httpRequest = putRequest();

            Context.ModifyHttpRequest context = mock(Context.ModifyHttpRequest.class);
            when(context.request()).thenReturn(PutObjectRequest.builder().bucket("b").key("k").build());
            when(context.httpRequest()).thenReturn(httpRequest);

            SdkHttpRequest result = interceptor.modifyHttpRequest(context, mock(ExecutionAttributes.class));

            assertSame(httpRequest, result);
            assertTrue(result.firstMatchingHeader(CONTENT_MD5_HEADER).isEmpty());
        }

        @Test
        @DisplayName("PutBucketCors 但无请求体时不做处理")
        void modifyHttpRequest_corsWithoutBody_unchanged() {
            SdkHttpRequest httpRequest = putRequest();

            Context.ModifyHttpRequest context = mock(Context.ModifyHttpRequest.class);
            when(context.request()).thenReturn(PutBucketCorsRequest.builder().bucket("b").build());
            when(context.httpRequest()).thenReturn(httpRequest);
            when(context.requestBody()).thenReturn(Optional.empty());

            SdkHttpRequest result = interceptor.modifyHttpRequest(context, mock(ExecutionAttributes.class));

            assertSame(httpRequest, result);
        }

    }

}