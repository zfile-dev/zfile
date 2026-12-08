package im.zhaojun.zfile.module.storage.support;

import lombok.Getter;
import software.amazon.awssdk.core.interceptor.Context;
import software.amazon.awssdk.core.interceptor.ExecutionAttributes;
import software.amazon.awssdk.core.interceptor.ExecutionInterceptor;
import software.amazon.awssdk.utils.IoUtils;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * 因响应体流只能读取一次，用此拦截器捕获 S3 listBuckets 原始响应 XML 缓存后构建等价新流返回。
 *
 * @author zhaojun
 */
@Getter
public final class S3ListBucketsXmlCapturingInterceptor implements ExecutionInterceptor {

    /**
     * 捕获到的 listBuckets 原始响应 XML, 读取失败或未发生响应时为 null。
     */
    private volatile String responseXml;

    @Override
    public Optional<InputStream> modifyHttpResponseContent(Context.ModifyHttpResponse context, ExecutionAttributes executionAttributes) {
        Optional<InputStream> responseBody = context.responseBody();
        if (responseBody.isEmpty()) {
            return responseBody;
        }
        try {
            byte[] raw = IoUtils.toByteArray(responseBody.get());
            responseXml = new String(raw, StandardCharsets.UTF_8);
            // 响应体流只能读一次, 缓冲后回填等价新流供 SDK 正常反序列化
            return Optional.of(new ByteArrayInputStream(raw));
        } catch (Exception e) {
            // 读取失败静默透传原始流, 仅区域信息缺失, 不影响 bucket 列表本身
            return responseBody;
        }
    }

}