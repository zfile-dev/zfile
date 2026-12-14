package im.zhaojun.zfile.core.util;

import cn.hutool.core.util.StrUtil;
import cn.hutool.core.util.URLUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.util.UriUtils;

import java.net.MalformedURLException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 字符串相关工具类
 *
 * @author zhaojun
 */
@Slf4j
public class StringUtils extends CharSequenceUtil implements StrPool {

    public static final String HTTP = "http";

    private static final String PROTOCOL_MARKER = "://";

    /**
     * 移除 URL 中的前后的所有 '/'
     *
     * @param   path
     *          路径
     *
     * @return  如 path = '/folder1/file1/', 返回 'folder1/file1'
     *          如 path = '///folder1/file1//', 返回 'folder1/file1'
     */
    public static String trimSlashes(String path) {
        path = trimStartSlashes(path);
        path = trimEndSlashes(path);
        return path;
    }


    /**
     * 移除 URL 中的前面的所有 '/'
     *
     * @param   path
     *          路径
     *
     * @return  如 path = '/folder1/file1', 返回 'folder1/file1'
     *          如 path = '//folder1/file1', 返回 'folder1/file1'
     *
     */
    public static String trimStartSlashes(String path) {
        if (isEmpty(path)) {
            return path;
        }

        while (path.startsWith(SLASH)) {
            path = path.substring(1);
        }

        return path;
    }


    /**
     * 移除 URL 中结尾的所有 '/'
     *
     * @param   path
     *          路径
     *
     * @return  如 path = '/folder1/file1/', 返回 '/folder1/file1'
     *          如 path = '/folder1/file1///', 返回 '/folder1/file1'
     */
    public static String trimEndSlashes(String path) {
        if (isEmpty(path)) {
            return path;
        }

        while (path.endsWith(SLASH)) {
            path = path.substring(0, path.length() - 1);
        }

        return path;
    }


    /**
     * 规范化逻辑绝对路径：去除首尾空白，合并连续的 '/'，补齐开头的 '/'，去除末尾的 '/'；
     * null、空白或只含 '/' 的输入返回根路径 "/"。保存与比较两侧使用同一规则，路径才能直接按字符串比较。
     * 协议头（如 "http://"）不做保留，输入应为站内逻辑路径而非 URL。
     *
     * @param   path
     *          路径，可为 null
     *
     * @return  如 path = '//a//b/', 返回 '/a/b'
     *          如 path = 'a/b', 返回 '/a/b'
     *          如 path = '/', '//', '' 或 null, 返回 '/'
     */
    public static String normalizeAbsolutePath(String path) {
        String trimmed = trim(path);
        if (isBlank(trimmed)) {
            return SLASH;
        }

        StringBuilder sb = new StringBuilder(trimmed.length() + 1);
        sb.append(SLASH_CHAR);
        for (int i = 0; i < trimmed.length(); i++) {
            char current = trimmed.charAt(i);
            if (current == SLASH_CHAR && sb.charAt(sb.length() - 1) == SLASH_CHAR) {
                continue;
            }
            sb.append(current);
        }

        int length = sb.length();
        if (length > 1 && sb.charAt(length - 1) == SLASH_CHAR) {
            sb.setLength(length - 1);
        }
        return sb.toString();
    }


    /**
     * 是否为根路径：null、空白或按 {@link #normalizeAbsolutePath(String)} 规范化后等于 "/" 时返回 true。
     *
     * @param   path
     *          路径，可为 null
     *
     * @return  是否为根路径
     */
    public static boolean isRootPath(String path) {
        return SLASH.equals(normalizeAbsolutePath(path));
    }


    /**
     * 去除路径中所有重复的 '/'，如果最开始的协议头前有 / 也一并去除。
     *
     * @param   path
     *          路径
     *
     * @return  如 path = '/folder1//file1/', 返回 '/folder1/file1/'
     *          如 path = '/folder1////file1///', 返回 '/folder1/file1/'
     */
    public static String removeDuplicateSlashes(String path) {
        if (isEmpty(path)) {
            return path;
        }

        int protocol = path.indexOf(PROTOCOL_MARKER);
        int start = 0;
        if (protocol >= 0) {
            while (start < protocol && path.charAt(start) == SLASH_CHAR) {
                start++;
            }
        }
        int pathStart = protocol < 0 ? 0 : protocol + PROTOCOL_MARKER.length();
        int duplicate = path.indexOf("//", pathStart);
        if (duplicate < 0) {
            return path.substring(start);
        }

        StringBuilder result = new StringBuilder(path.length());
        result.append(path, start, duplicate + 1);
        for (int i = duplicate + 2; i < path.length(); i++) {
            char c = path.charAt(i);
            if (c != SLASH_CHAR || path.charAt(i - 1) != SLASH_CHAR) {
                result.append(c);
            }
        }
        return result.toString();
    }


    /**
     * 去除路径中所有重复的 '/', 并且去除结尾的 '/'
     *
     * @param   path
     *          路径
     *
     * @return  如 path = '/folder1//file1/', 返回 '/folder1/file1'
     *          如 path = '///folder1////file1///', 返回 '/folder1/file1'
     */
    public static String removeDuplicateSlashesAndTrimEnd(String path) {
        path = removeDuplicateSlashes(path);
        path = trimEndSlashes(path);
        return path;
    }


    /**
     * 同 {@link #concat(String...)}，并去除结果开头的 '/'。
     *
     * @param   strs
     *          拼接的字符数组
     *
     * @return  拼接结果
     */
    public static String concatTrimStartSlashes(String... strs) {
        return trimStartSlashes(concat(strs));
    }


    /**
     * 同 {@link #concat(String...)}，并去除结果结尾的 '/'。
     *
     * @param   strs
     *          拼接的字符数组
     *
     * @return  拼接结果
     */
    public static String concatTrimEndSlashes(String... strs) {
        return trimEndSlashes(concat(strs));
    }


    /**
     * 拼接 URL 各段，并去除重复的 '/'，http:// 和 https:// 头部不受影响。
     *
     * @param   strs
     *          拼接的字符数组
     *
     * @return  拼接结果
     */
    public static String concat(String... strs) {
        if (strs.length == 1 && strs[0] != null && strs[0].startsWith(SLASH)) {
            return removeDuplicateSlashes(strs[0]);
        }
        // 目录列表中的绝对路径和单个文件名通常已经规范化，无需先拼出重复斜杠再去重。
        if (strs.length == 2 && strs[0] != null && strs[0].startsWith(SLASH) && strs[0].indexOf(':') < 0
                && !strs[0].contains("//")
                && !isEmpty(strs[1]) && strs[1].indexOf(SLASH_CHAR) < 0) {
            return strs[0].endsWith(SLASH) ? strs[0] + strs[1] : strs[0] + SLASH + strs[1];
        }
        StringBuilder sb = new StringBuilder(SLASH);
        for (int i = 0; i < strs.length; i++) {
            String str = strs[i];
            if (isEmpty(str)) {
                continue;
            }
            sb.append(str);
            if (i != strs.length - 1) {
                sb.append(SLASH_CHAR);
            }
        }
        return removeDuplicateSlashes(sb.toString());
    }


    /**
     * 同 {@link #concat(String...)}，并可按 {@link #encodeAllIgnoreSlashes(String)} 对拼接结果编码。
     *
     * @param   encodeAllIgnoreSlashes
     *          是否 encode 编码 (忽略 /)
     *
     * @param   strs
     *          拼接的字符数组
     *
     * @return  拼接结果
     */
    public static String concat(boolean encodeAllIgnoreSlashes, String... strs) {
        String res = concat(strs);
        if (encodeAllIgnoreSlashes) {
            return encodeAllIgnoreSlashes(res);
        } else {
            return res;
        }
    }


    /**
     * 替换 URL 中的 Host 部分，如替换 http://a.com/1.txt 为 https://abc.com/1.txt
     *
     * @param   originUrl
     *          原 URL
     *
     * @param   replaceHost
     *          替换的 HOST
     *
     * @return  替换后的 URL
     */
    public static String replaceHost(String originUrl, String replaceHost) {
        try {
            String path = new URL(originUrl).getFile();
            return concat(replaceHost, path);
        } catch (MalformedURLException e) {
            log.error("替换 URL Host 失败", e);
        }
        return null;
    }


    /**
     * 编码全部字符
     *
     * @param   str
     *          被编码内容
     *
     * @return  编码后的字符
     */
    public static String encodeAllIgnoreSlashes(String str) {
        if (isEmpty(str)) {
            return str;
        }

        for (int i = 0; i < str.length(); i++) {
            char c = str.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || c == '/' || c == '-' || c == '.' || c == '_' || c == '~') {
                continue;
            }
            // 字面量 %2F 会变成 %252F，只有真实的分隔符会被还原。
            return UriUtils.encode(str, StandardCharsets.UTF_8).replace("%2F", SLASH);
        }
        return str;
    }


    /**
     * 解码 URL, 默认使用 UTF8 编码. 不会将 + 转为空格.
     *
     * @param   url
     *          被解码内容
     *
     * @return  解码后的内容
     */
    public static String decode(String url) {
        return URLUtil.decode(url, StandardCharsets.UTF_8, false);
    }


    /**
     * 移除字符串中所有换行符并去除前后空格
     *
     * @param   str
     *          URL
     *
     * @return  移除协议后的 URL
     */
    public static String removeAllLineBreaksAndTrim(String str) {
        String removeResult = StrUtil.removeAllLineBreaks(str);
        return trim(removeResult);
    }


    /**
     * 移除字符串前后空格
     *
     * @param   str
     *          字符串
     *
     * @return  移除前后空格后的字符串
     */
    public static String trim(final String str) {
        return str == null ? null : str.trim();
    }


    /**
     * 按行拆分多行配置（黑名单、请求头、规则表达式等），每行去除首尾空白并忽略空白行，
     * 保存时的校验与运行时匹配因此得到相同的行；Windows 换行留下的 {@code \r} 随首尾空白一并去除。
     *
     * @param   value
     *          多行文本，可为 null
     *
     * @return  非空白的行，value 为 null 或空白时返回空列表
     */
    public static List<String> splitLines(String value) {
        return split(value, LF, true, true);
    }


    /**
     * 是否包含特定字符，忽略大小写，如果给定两个参数都为{@code null}，返回true
     *
     * @param str     被检测字符串
     * @param testStr 被测试是否包含的字符串
     * @return 是否包含
     */
    public static boolean containsIgnoreCase(CharSequence str, CharSequence testStr) {
        if (null == str) {
            return null == testStr;
        }
        return StrUtil.indexOfIgnoreCase(str, testStr) > -1;
    }

}