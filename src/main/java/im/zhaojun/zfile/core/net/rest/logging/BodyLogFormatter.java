package im.zhaojun.zfile.core.net.rest.logging;

import im.zhaojun.zfile.core.net.rest.config.RestClientProfile;
import im.zhaojun.zfile.core.net.rest.support.MediaTypeUtils;
import im.zhaojun.zfile.core.util.LogSanitizer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import org.springframework.http.MediaType;

/**
 * HTTP 请求/响应体日志格式化工具。
 *
 * <p>文本类型（或未声明类型但内容像文本）按文本输出，其余按 Base64 编码输出，
 * 支持长度截断以避免日志过大。</p>
 */
public final class BodyLogFormatter {

    private BodyLogFormatter() {
    }

    /**
     * 格式化请求/响应体用于日志输出。
     *
     * @param body      请求/响应体字节数组
     * @param mediaType 内容类型
     * @param profile   客户端配置
     * @return 格式化结果
     */
    public static BodyLogResult format(byte[] body, MediaType mediaType,
                                       RestClientProfile profile) {
        if (body == null || body.length == 0) {
            return new BodyLogResult("plain", 0, false, "");
        }
        // 纯二进制类型直接跳过内容输出
        if (MediaTypeUtils.isPureBinary(mediaType)) {
            return new BodyLogResult("skipped", body.length, false, "[binary stream]");
        }
        int max = Math.max(profile.getLogMaxBody(), 0);
        boolean truncated = max > 0 && body.length > max;
        byte[] effective = truncated ? slice(body, max) : body;

        boolean treatAsText = MediaTypeUtils.isText(mediaType)
                || (mediaType == null && MediaTypeUtils.looksLikeText(effective));

        String mode = treatAsText ? "plain" : "base64";
        String payload;
        if (treatAsText) {
            Charset charset = mediaType != null && mediaType.getCharset() != null
                    ? mediaType.getCharset()
                    : StandardCharsets.UTF_8;
            payload = LogSanitizer.sanitize(new String(effective, charset));
        } else {
            payload = Base64.getEncoder().encodeToString(effective);
        }

        if (truncated) {
            payload = payload
                    + "... [truncated, logged="
                    + effective.length
                    + " bytes / total="
                    + body.length
                    + " bytes]";
        }

        return new BodyLogResult(mode, body.length, truncated, payload);
    }

    private static byte[] slice(byte[] input, int max) {
        if (input.length <= max) {
            return input;
        }
        return Arrays.copyOf(input, max);
    }

    public record BodyLogResult(String mode, int length, boolean truncated, String payload) {
    }

}