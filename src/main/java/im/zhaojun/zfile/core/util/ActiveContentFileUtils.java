package im.zhaojun.zfile.core.util;

import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;

/**
 * 按文件名推导 MIME，识别可执行脚本的 HTML、XHTML 和 SVG 文件。
 * 上传校验与下载响应共用 {@link MediaTypeFactory} 的类型判定。
 *
 * @author zhaojun
 */
public final class ActiveContentFileUtils {

    /**
     * SVG 图片的 MIME 类型，Spring {@link MediaType} 未提供内置常量.
     */
    public static final MediaType IMAGE_SVG = MediaType.valueOf("image/svg+xml");

    private ActiveContentFileUtils() {
    }

    /**
     * 判断 MIME 是否为可直接渲染并执行脚本的文档类型（HTML/XHTML）.
     *
     * @param   mediaType
     *          MIME 类型
     * @return  是否为可渲染文档类型
     */
    public static boolean isRenderableHtml(MediaType mediaType) {
        if (mediaType == null) {
            return false;
        }
        return MediaType.TEXT_HTML.equalsTypeAndSubtype(mediaType)
                || MediaType.APPLICATION_XHTML_XML.equalsTypeAndSubtype(mediaType);
    }

    /**
     * 判断 MIME 是否为 SVG 图片.
     * SVG 通过 img 加载时不执行脚本，但导航直开时可能执行脚本。
     *
     * @param   mediaType
     *          MIME 类型
     * @return  是否为 SVG 图片
     */
    public static boolean isSvg(MediaType mediaType) {
        return mediaType != null && IMAGE_SVG.equalsTypeAndSubtype(mediaType);
    }

    /**
     * 判断文件名是否为可执行内容（可渲染文档或 SVG）.
     *
     * @param   fileName
     *          文件名称
     * @return  是否为可执行内容文件
     */
    public static boolean isActiveContent(String fileName) {
        if (fileName == null) {
            return false;
        }
        MediaType mediaType = resolveMediaType(fileName);
        return isRenderableHtml(mediaType) || isSvg(mediaType);
    }

    private static MediaType resolveMediaType(String fileName) {
        return MediaTypeFactory.getMediaType(fileName).orElse(MediaType.APPLICATION_OCTET_STREAM);
    }

}