package im.zhaojun.zfile.core.io;

import org.springframework.core.io.InputStreamResource;

import java.io.InputStream;

/**
 * 包装输入流并返回调用方提供的内容长度，使响应能写出 Content-Length。
 *
 * @author zhaojun
 */
public class EnsureContentLengthInputStreamResource extends InputStreamResource {

    private final long contentLength;

    public EnsureContentLengthInputStreamResource(InputStream inputStream, long contentLength) {
        super(inputStream);
        this.contentLength = contentLength;
    }

    @Override
    public long contentLength() {
        return contentLength;
    }

}