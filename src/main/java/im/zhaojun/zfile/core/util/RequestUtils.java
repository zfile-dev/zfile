package im.zhaojun.zfile.core.util;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRange;
import org.springframework.util.CollectionUtils;

public class RequestUtils {

    public static HttpRange getRequestRange(HttpServletRequest request) {
        String rangeHeader = request.getHeader(HttpHeaders.RANGE);
        if (rangeHeader == null) {
            return null;
        }
        return CollectionUtils.firstElement(HttpRange.parseRanges(rangeHeader));
    }

    /**
     * 计算 Range 的起始偏移和区间长度，均使用 long 以支持大文件。
     * 调用方按偏移读取后仍须限制读取长度，确保响应体与 Content-Length 一致。
     *
     * @param   range
     *          已解析的 HttpRange
     *
     * @param   fileSize
     *          文件总大小
     *
     * @return  字节区间(skip 起始偏移, length 区间长度)
     */
    public static ByteRangeSegment resolveByteRangeSegment(HttpRange range, long fileSize) {
        long skip = range.getRangeStart(fileSize);
        long endPos = range.getRangeEnd(fileSize);
        return new ByteRangeSegment(skip, endPos - skip + 1);
    }

    /**
     * 优先从 HTTP Content-Range 中解析文件总大小，如不存在，则返回 contentLength
     *
     * @param   contentRange
     *          Content-Range 响应头，可为 null
     * @param   contentLength
     *          Content-Length 响应头，可为 null
     * @return  文件总大小；无法解析时回退 Content-Length
     */
    public static Long resolveTotalSizeFromContentRange(String contentRange, Long contentLength) {
        if (contentRange != null) {
            int slashIndex = contentRange.lastIndexOf('/');
            if (slashIndex >= 0 && slashIndex < contentRange.length() - 1) {
                String total = contentRange.substring(slashIndex + 1).trim();
                if (!"*".equals(total)) {
                    try {
                        return Long.parseLong(total);
                    } catch (NumberFormatException ignored) {
                        // Content-Range 中的总长度无效，改读 Content-Length。
                    }
                }
            }
        }
        return contentLength;
    }

    /**
     * 字节区间.
     *
     * @param   skip
     *          起始偏移(需跳过的字节数)
     *
     * @param   length
     *          区间长度
     */
    public record ByteRangeSegment(long skip, long length) {
    }

}