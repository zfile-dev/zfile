package im.zhaojun.zfile.core.util;

import im.zhaojun.zfile.core.constant.ZFileConstant;
import im.zhaojun.zfile.core.constant.ZFileHttpHeaderConstant;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.biz.GetPreviewTextContentBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClientResponseException;

import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/**
 * 网络相关工具
 *
 * @author zhaojun
 */
public class HttpUtil {

    /**
     * 获取 URL 对应的文件内容。正文最多读取预览上限加一个字节：响应声明的 Content-Length 超限时不读取正文，
     * 未声明长度（如分块传输）时读到超限即中止。
     *
     * @param   url
     *          文件 URL
     *
     * @return  文件内容
     *
     * @throws  BizException
     *          正文超过 {@link ZFileConstant#TEXT_MAX_FILE_SIZE_KB} 时抛出 {@link ErrorCode#BIZ_PREVIEW_FILE_SIZE_EXCEED}
     */
    public static String getTextContent(String url) {
        return getTextContent(url, false);
    }

    /** 站内代理应直接返回错误状态，避免跟随错误页跳转后把 HTML 当成文件内容。 */
    public static String getTextContent(String url, boolean localProxy) {
        long maxFileSize = 1024 * ZFileConstant.TEXT_MAX_FILE_SIZE_KB;

        byte[] result;
        try {
            // 关闭请求工厂的响应缓冲，否则正文会在 readNBytes 之前被完整读入内存，上限失效。
            result = RestClientSupport.createHandle(builder -> builder.disableBuffering(true).followRedirects(!localProxy))
                    .getRestClient()
                    .get()
                    // 传入 URI 避免 RestClient 再次编码已有 URL，否则特殊字符路径会导致签名校验失败。
                    .uri(URI.create(url))
                    .headers(headers -> {
                        if (localProxy) {
                            headers.set(ZFileHttpHeaderConstant.AXIOS_REQUEST, "true");
                        }
                    })
                    .exchange((_, response) -> {
                        if (localProxy && response.getStatusCode().value() == HttpStatus.NOT_FOUND.value()) {
                            throw new NotFoundAccessException(ErrorCode.BIZ_FILE_NOT_EXIST);
                        }
                        if (!response.getStatusCode().is2xxSuccessful()) {
                            throw new RestClientResponseException("获取文本内容失败", response.getStatusCode(),
                                    response.getStatusText(), response.getHeaders(), null, null);
                        }
                        if (response.getHeaders().getContentLength() > maxFileSize) {
                            throw new BizException(ErrorCode.BIZ_PREVIEW_FILE_SIZE_EXCEED);
                        }
                        try (InputStream body = response.getBody()) {
                            byte[] bytes = body.readNBytes((int) maxFileSize + 1);
                            if (bytes.length > maxFileSize) {
                                throw new BizException(ErrorCode.BIZ_PREVIEW_FILE_SIZE_EXCEED);
                            }
                            return bytes;
                        }
                    });
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new GetPreviewTextContentBizException(url, e);
        }

        // 响应无 charset 时按 UTF-8 解码（readme、m3u8 均为 UTF-8），不使用 ISO-8859-1 默认值。
        return result == null ? "" : new String(result, StandardCharsets.UTF_8);
    }

}