package im.zhaojun.zfile.core.util;

import im.zhaojun.zfile.core.exception.biz.FilePathSecurityBizException;
import org.apache.commons.io.FilenameUtils;

import java.io.File;
import java.io.IOException;

/**
 * 文件相关工具类
 *
 * @author zhaojun
 */
public class FileUtils {

    public static String getName(final String fileName) {
        if (fileName == null) {
            return null;
        }

        int i = fileName.lastIndexOf(CharSequenceUtil.SLASH_CHAR);
        if (i >= 0) {
            return fileName.substring(i + 1);
        }

        return fileName;
    }

    public static String getParentPath(final String fileName) {
        String fullPathNoEndSeparator = FilenameUtils.getFullPathNoEndSeparator(StringUtils.trimEndSlashes(fileName));
        if (fullPathNoEndSeparator == null || fullPathNoEndSeparator.isEmpty()) {
            return StringUtils.SLASH;
        }
        return fullPathNoEndSeparator;
    }

    public static String getExtension(final String fileName) {
        if (fileName == null) {
            return null;
        }

        int i = fileName.lastIndexOf('.');
        if (i > 0 && i < fileName.length() - 1) {
            return fileName.substring(i + 1);
        }

        return "";
    }

    /**
     * 拒绝普通或 URL 编码的 {@code .}、{@code ..} 路径段，兼容两种斜杠分隔符；
     * 同时覆盖经 Windows 文件 API 尾随规范化（剥离段尾空格和点）后等价于 {@code ..} 的段形态。
     *
     * @param   paths
     *          待检查的文件路径（可变参数）
     *
     * @throws  FilePathSecurityBizException
     *          文件路径包含非法字符时抛出此异常
     */
    public static void checkPathSecurity(String... paths) {
        for (String path : paths) {
            if (containsRelativePathSegment(path)) {
                throw new FilePathSecurityBizException(path);
            }
        }
    }

    private static boolean containsRelativePathSegment(String path) {
        if (path == null) {
            return false;
        }

        // 只解码校验副本，保留实际文件名；多次转发解码也不能产生目录跳转。
        while (true) {
            int start = 0;
            for (int i = 0; i <= path.length(); i++) {
                if (i == path.length() || path.charAt(i) == '/' || path.charAt(i) == '\\') {
                    if (start < i && path.charAt(start) == '.' && isRelativePathSegment(path.substring(start, i))) {
                        return true;
                    }
                    start = i + 1;
                }
            }
            if (path.indexOf('%') < 0) {
                return false;
            }
            String decodedPath = StringUtils.decode(path);
            if (path.equals(decodedPath)) {
                return false;
            }
            path = decodedPath;
        }
    }

    private static boolean isRelativePathSegment(String segment) {
        if (".".equals(segment) || "..".equals(segment)) {
            return true;
        }
        return isWindowsNormalizedParentSegment(segment);
    }

    /**
     * 判断路径段是否会被 Windows 文件 API 的尾随规范化（剥离段尾的空格和点）归一化为 {@code ..}。
     *
     * <p>".." 之后的尾随部分只含空格和点且至少含一个空格时，剥离后等价于上级目录，
     * 如 {@code ".. "}、{@code ".. ."}、{@code "... "}；纯点段（如 {@code "..."}）尾随无空格
     * 不会被剥离，仍按普通文件名处理。
     */
    private static boolean isWindowsNormalizedParentSegment(String segment) {
        if (!segment.startsWith("..") || segment.indexOf(' ') < 2) {
            return false;
        }
        for (int i = 2; i < segment.length(); i++) {
            char c = segment.charAt(i);
            if (c != ' ' && c != '.') {
                return false;
            }
        }
        return true;
    }

    /**
     * 拒绝含 {@code /} 或 {@code \} 路径分隔符的文件名。
     *
     * @param   names
     *          待检查的文件名（可变参数）
     *
     * @throws  FilePathSecurityBizException
     *          文件名包含非法字符时抛出此异常
     */
    public static void checkNameSecurity(String... names) {
        checkPathSecurity(names);
        for (String name : names) {
            if (StringUtils.containsAny(name, "\\", StringUtils.SLASH)) {
                throw new FilePathSecurityBizException(name);
            }
        }
    }

    /**
     * 校验目标文件解析符号链接后的真实路径仍位于基路径内，防止符号链接逃逸出存储根目录。
     *
     * @param   canonicalBasePath
     *          基路径的 canonical 形态（由调用方预先解析并缓存）
     *
     * @param   target
     *          待校验的目标文件，不要求已存在
     *
     * @throws  FilePathSecurityBizException
     *          目标真实路径越出基路径，或 canonical 解析失败
     */
    public static void assertPathWithinBase(String canonicalBasePath, File target) {
        String canonicalTargetPath;
        try {
            canonicalTargetPath = target.getCanonicalPath();
        } catch (IOException e) {
            throw new FilePathSecurityBizException(target.getPath());
        }
        // 拼接分隔符做前缀判定，防止 /data/foo 误匹配 /data/foobar；基路径为文件系统根时本身已以分隔符结尾
        String baseWithSeparator = canonicalBasePath.endsWith(File.separator)
                ? canonicalBasePath
                : canonicalBasePath + File.separator;
        if (!canonicalTargetPath.equals(canonicalBasePath) && !canonicalTargetPath.startsWith(baseWithSeparator)) {
            throw new FilePathSecurityBizException(target.getPath());
        }
    }

}