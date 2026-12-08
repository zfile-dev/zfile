package im.zhaojun.zfile.core.net.rest.support;

import java.util.Set;
import org.springframework.http.MediaType;

/**
 * Content-Type 判断工具。
 */
public final class MediaTypeUtils {

    /**
     * 文本类型后缀，匹配 application/*+json、application/*+xml 等。
     */
    private static final Set<String> TEXT_SUFFIXES = Set.of("+json", "+xml", "+yaml");

    /**
     * 二进制判断阈值：不可打印字符超过此比例时认为是二进制内容。
     * 5% 是经验值，可覆盖大部分 UTF-8 文本（含中文等多字节字符）。
     */
    private static final double BINARY_THRESHOLD = 0.05;

    private MediaTypeUtils() {
    }

    /**
     * 判断 MediaType 是否为文本类型。
     */
    public static boolean isText(MediaType mediaType) {
        if (mediaType == null) {
            return false;
        }
        String type = mediaType.getType().toLowerCase();
        String subtype = mediaType.getSubtype().toLowerCase();

        // 前缀匹配：text/*
        if ("text".equals(type)) {
            return true;
        }

        // 完整类型匹配
        if ("application".equals(type)) {
            if ("json".equals(subtype) || "xml".equals(subtype)
                    || "javascript".equals(subtype)
                    || "x-www-form-urlencoded".equals(subtype)
                    || "yaml".equals(subtype) || "x-yaml".equals(subtype)) {
                return true;
            }
        }

        // 后缀匹配（如 application/problem+json）
        for (String suffix : TEXT_SUFFIXES) {
            if (subtype.endsWith(suffix)) {
                return true;
            }
        }

        return false;
    }

    /**
     * 判断 MediaType 是否为纯二进制类型（日志输出无意义）。
     */
    public static boolean isPureBinary(MediaType mediaType) {
        if (mediaType == null) {
            return false;
        }
        String type = mediaType.getType().toLowerCase();
        String subtype = mediaType.getSubtype().toLowerCase();

        // image/audio/video（svg 除外）
        if ("image".equals(type)) {
            return !"svg+xml".equals(subtype);
        }
        if ("audio".equals(type) || "video".equals(type)) {
            return true;
        }
        // application 下的常见二进制类型
        if ("application".equals(type)) {
            return "octet-stream".equals(subtype)
                    || "zip".equals(subtype)
                    || "gzip".equals(subtype)
                    || "x-gzip".equals(subtype)
                    || "pdf".equals(subtype)
                    || "x-tar".equals(subtype)
                    || "x-rar-compressed".equals(subtype)
                    || "x-7z-compressed".equals(subtype);
        }
        return false;
    }

    /**
     * 探测字节内容是否为可打印文本。
     * Content-Type 缺失时，根据内容判断是否为文本。
     *
     * @param data 字节数据（建议传入前 512 字节即可）
     * @return 是否看起来像文本
     */
    public static boolean looksLikeText(byte[] data) {
        if (data == null || data.length == 0) {
            return true;
        }
        // 检查是否包含过多不可打印字符
        int nonPrintable = 0;
        for (byte b : data) {
            int ub = b & 0xFF;
            // 允许：可打印 ASCII (0x20-0x7E)、空白控制符 0x09-0x0D (制表、换行、垂直制表、换页、回车)
            // 以及 UTF-8 多字节序列的高位字节 (0x80-0xFF)
            if (ub < 0x09 || (ub > 0x0D && ub < 0x20) || ub == 0x7F) {
                nonPrintable++;
            }
        }
        // 如果不可打印字符超过阈值，认为是二进制
        return nonPrintable <= data.length * BINARY_THRESHOLD;
    }

}