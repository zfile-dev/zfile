package im.zhaojun.zfile.core.util;

import cn.hutool.core.text.StrSplitter;
import jakarta.annotation.Nullable;

import java.util.Collection;
import java.util.List;

/**
 * 字符串工具类
 *
 * @author zhaojun
 */
public class CharSequenceUtil implements CharPool {

    /**
     * 字符串常量：空字符串 {@code ""}
     */
    private static final String EMPTY = "";


    /**
     * 获取 CharSequence 的长度, 如果为 null, 返回 0
     *
     * @param   ch
     *          要获取长度的 CharSequence, 可能为 null
     *
     * @return  CharSequence 的长度
     */
    public static int length(final @Nullable CharSequence ch) {
        return ch == null ? 0 : ch.length();
    }


    /**
     * {@link CharSequence} 转为字符串
     *
     * @param   cs
     *          {@link CharSequence}
     *
     * @return  字符串
     */
    private static String str(final @Nullable CharSequence cs) {
        return null == cs ? null : cs.toString();
    }


    /**
     * 判断 CharSequence 是否为空
     *
     * @param   cs
     *          {@link CharSequence}
     *
     * @return  是否为空
     */
    public static boolean isEmpty(final @Nullable CharSequence cs) {
        return cs == null || cs.isEmpty();
    }


    /**
     * CharSequence 是否不为空
     *
     * @param   cs
     *          {@link CharSequence}
     *
     * @return  是否不为空
     */
    public static boolean isNotEmpty(final @Nullable CharSequence cs) {
        return !isEmpty(cs);
    }


    /**
     * 判断是否全部为 null 或空串；数组为 null 或无元素时返回 true，纯空白字符串不算空串。
     *
     * @param   strs
     *          字符串列表
     *
     * @return  所有字符串是否都为空
     */
    public static boolean isAllEmpty(final @Nullable CharSequence... strs) {
        if (strs == null) {
            return true;
        }

        for (CharSequence str : strs) {
            if (isNotEmpty(str)) {
                return false;
            }
        }
        return true;
    }

    /**
     * 判断是否包含 null 或空串；数组为 null 或无元素时也返回 true，纯空白字符串不算空串。
     *
     * @param   strs
     *          字符串列表
     *
     * @return  是否包含空字符串
     */
    public static boolean hasEmpty(final @Nullable CharSequence... strs) {
        if (ArrayUtils.isEmpty(strs)) {
            return true;
        }

        for (CharSequence str : strs) {
            if (isEmpty(str)) {
                return true;
            }
        }
        return false;
    }


    /**
     * 字符串是否为空白；null、空串或仅含空白字符时返回 true
     *
     * @param   ch
     *          要判断的字符串, 可能为 null
     *
     * @return  是否为空白
     */
    public static boolean isBlank(final @Nullable CharSequence ch) {
        final int strLen = ch == null ? 0 : ch.length();
        if (strLen == 0) {
            return true;
        }
        for (int i = 0; i < strLen; i++) {
            if (!Character.isWhitespace(ch.charAt(i))) {
                return false;
            }
        }
        return true;
    }


    /**
     * 字符串是否不为空白，{@link #isBlank(CharSequence)} 的取反
     *
     * @param   cs
     *          字符串
     *
     * @return  是否不为空白
     */
    public static boolean isNotBlank(final @Nullable CharSequence cs) {
        return !isBlank(cs);
    }


    /**
     * 比较两个 CharSequence 是否相等, 区分大小写, 如果两个都为 null, 返回 true
     *
     * @param   cs1
     *          CharSequence 1, 可能为 null
     *
     * @param   cs2
     *          CharSequence 2, 可能为 null
     *
     * @return  是否相等
     */
    public static boolean equals(final @Nullable CharSequence cs1, final @Nullable CharSequence cs2) {
        if (cs1 == cs2) {
            return true;
        }
        if (cs1 == null || cs2 == null) {
            return false;
        }
        if (cs1.length() != cs2.length()) {
            return false;
        }
        if (cs1 instanceof String && cs2 instanceof String) {
            return cs1.equals(cs2);
        }
        // 逐个比较
        final int length = cs1.length();
        for (int i = 0; i < length; i++) {
            if (cs1.charAt(i) != cs2.charAt(i)) {
                return false;
            }
        }
        return true;
    }


    /**
     * 比较两个 CharSequence 是否相等, 可以选择是否忽略大小写, 如果两个都为 null, 返回 true
     *
     * @param   cs1
     *          字符串 1
     *
     * @param   cs2
     *          字符串 2
     *
     * @param   ignoreCase
     *          是否忽略大小写
     *
     * @return  是否相等
     */
    private static boolean equals(final @Nullable CharSequence cs1, final @Nullable CharSequence cs2, boolean ignoreCase) {
        return ignoreCase ? equalsIgnoreCase(cs1, cs2) : equals(cs1, cs2);
    }


    /**
     * 字符串是否相等, 忽略大小写
     *
     * @param   cs1
     *          字符串 1
     *
     * @param   cs2
     *          字符串 2
     *
     * @return  忽略大小写后是否相等
     */
    public static boolean equalsIgnoreCase(final @Nullable CharSequence cs1, final @Nullable CharSequence cs2) {
        if (cs1 == cs2) {
            return true;
        }
        if (cs1 == null || cs2 == null) {
            return false;
        }
        if (cs1.length() != cs2.length()) {
            return false;
        }

        return cs1.toString().equalsIgnoreCase(cs2.toString());
    }


    /**
     * 切分字符串，分隔符不存在时返回只含原字符串的列表，原字符串为空时返回空列表
     *
     * @param   str
     *          被切分的字符串
     *
     * @param   separator
     *          分隔符
     *
     * @return  切分后的集合
     */
    public static List<String> split(final CharSequence str, final CharSequence separator) {
        return split(str, separator, false, false);
    }


    /**
     * 切分字符串
     *
     * @param   str
     *          被切分的字符串
     *
     * @param   separator
     *          分隔符字符
     *
     * @param   isTrim
     *          是否去除切分字符串后每个元素两边的空格
     *
     * @param   ignoreEmpty
     *          是否忽略空串
     *
     * @return  切分后的集合
     */
    public static List<String> split(CharSequence str, CharSequence separator, boolean isTrim, boolean ignoreEmpty) {
        return split(str, separator, 0, isTrim, ignoreEmpty);
    }


    /**
     * 切分字符串
     *
     * @param   str
     *          被切分的字符串
     *
     * @param   separator
     *          分隔符字符
     *
     * @param   limit
     *          限制分片数，-1 不限制
     *
     * @param   isTrim
     *          是否去除切分字符串后每个元素两边的空格
     *
     * @param   ignoreEmpty
     *          是否忽略空串
     *
     * @return  切分后的集合
     */
    private static List<String> split(CharSequence str, CharSequence separator, int limit, boolean isTrim, boolean ignoreEmpty) {
        final String separatorStr = (null == separator) ? null : separator.toString();
        return StrSplitter.split(str, separatorStr, limit, isTrim, ignoreEmpty);
    }


    /**
     * 指定字符串是否在字符串中出现过
     *
     * @param   str
     *          字符串
     *
     * @param   searchStr
     *          被查找的字符串
     *
     * @return  是否包含
     */
    public static boolean contains(final @Nullable CharSequence str, final @Nullable CharSequence searchStr) {
        if (null == str || null == searchStr) {
            return false;
        }
        return str.toString().contains(searchStr);
    }


    /**
     * 查找指定字符串是否包含指定字符串列表中的任意一个字符串
     *
     * @param   str
     *          指定字符串
     *
     * @param   testStrs
     *          需要检查的字符串数组
     *
     * @return  是否包含任意一个字符串
     */
    public static boolean containsAny(final @Nullable CharSequence str, final @Nullable  CharSequence... testStrs) {
        if (isEmpty(str) || ArrayUtils.isEmpty(testStrs)) {
            return false;
        }
        for (CharSequence checkStr : testStrs) {
            if (null != checkStr && str.toString().contains(checkStr)) {
                return true;
            }
        }
        return false;
    }


    /**
     * 以 conjunction 为分隔符将多个对象转换为字符串
     *
     * @param   conjunction
     *          分隔符
     *
     * @param   objs
     *          数组
     *
     * @return  连接后的字符串
     */
    public static String join(CharSequence conjunction, Object... objs) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < objs.length; i++) {
            Object item = objs[i];
            sb.append(item);
            if (i < objs.length - 1) {
                sb.append(conjunction);
            }
        }
        return sb.toString();
    }


    /**
     * 以 conjunction 为分隔符将 Collection 对象转换为字符串
     *
     * @param   conjunction
     *          分隔符
     *
     * @param   collection
     *          集合
     *
     * @return  连接后的字符串
     */
    public static String join(CharSequence conjunction, Collection<?> collection) {
        StringBuilder sb = new StringBuilder();
        for (Object item : collection) {
            sb.append(item).append(conjunction);
        }
        if (!sb.isEmpty()) {
            sb.delete(sb.length() - conjunction.length(), sb.length());
        }
        return sb.toString();
    }


    /**
     * 是否以指定字符串开头
     *
     * @param   str
     *          被监测字符串
     *
     * @param   prefix
     *          开头字符串
     *
     * @return  是否以指定字符串开头
     */
    public static boolean startWith(CharSequence str, CharSequence prefix) {
        return startWith(str, prefix, false);
    }


    /**
     * 是否以指定字符串开头，忽略大小写
     *
     * @param   str
     *          被监测字符串
     *
     * @param   prefix
     *          开头字符串
     *
     * @return  是否以指定字符串开头
     */
    public static boolean startWithIgnoreCase(CharSequence str, CharSequence prefix) {
        return startWith(str, prefix, true);
    }


    /**
     * 同 {@link #startWith(CharSequence, CharSequence, boolean, boolean)}，不排除与前缀相等的情况。
     *
     * @param   str
     *          被监测字符串
     *
     * @param   prefix
     *          开头字符串
     *
     * @param   ignoreCase
     *          是否忽略大小写
     *
     * @return  是否以指定字符串开头
     */
    private static boolean startWith(CharSequence str, CharSequence prefix, boolean ignoreCase) {
        return startWith(str, prefix, ignoreCase, false);
    }


    /**
     * 判断字符串是否以指定前缀开头，可忽略大小写或排除与前缀相等的情况。
     * 任一参数为 null 时，仅在两者均为 null 且 ignoreEquals 为 false 时返回 true。
     *
     * @param   str
     *          被监测字符串
     *
     * @param   prefix
     *          开头字符串
     *
     * @param   ignoreCase
     *          是否忽略大小写
     *
     * @param   ignoreEquals
     *          是否忽略字符串相等的情况
     *
     * @return  是否以指定字符串开头
     */
    private static boolean startWith(final @Nullable CharSequence str, final @Nullable CharSequence prefix, boolean ignoreCase, boolean ignoreEquals) {
        if (null == str || null == prefix) {
            if (ignoreEquals) {
                return false;
            }
            return null == str && null == prefix;
        }

        boolean isStartWith = str.toString()
                .regionMatches(ignoreCase, 0, prefix.toString(), 0, prefix.length());

        if (isStartWith) {
            return (!ignoreEquals) || (!equals(str, prefix, ignoreCase));
        }
        return false;
    }


    /**
     * 是否以指定字符串结尾
     *
     * @param   str
     *          被监测字符串
     *
     * @param   suffix
     *          结尾字符串
     *
     * @return  是否以指定字符串结尾
     */
    public static boolean endWith(final @Nullable CharSequence str, final @Nullable CharSequence suffix) {
        return endWith(str, suffix, false);
    }


    /**
     * 同 {@link #endWith(CharSequence, CharSequence, boolean, boolean)}，不排除与后缀相等的情况。
     *
     * @param   str
     *          被监测字符串
     *
     * @param   suffix
     *          结尾字符串
     *
     * @param   ignoreCase
     *          是否忽略大小写
     *
     * @return  是否以指定字符串结尾
     */
    private static boolean endWith(final @Nullable CharSequence str, final @Nullable CharSequence suffix, boolean ignoreCase) {
        return endWith(str, suffix, ignoreCase, false);
    }


    /**
     * 判断字符串是否以指定后缀结尾，可忽略大小写或排除与后缀相等的情况。
     * 任一参数为 null 时，仅在两者均为 null 且 ignoreEquals 为 false 时返回 true。
     *
     * @param   str
     *          被监测字符串
     *
     * @param   suffix
     *          结尾字符串
     *
     * @param   ignoreCase
     *          是否忽略大小写
     *
     * @param   ignoreEquals
     *          是否忽略字符串相等的情况
     *
     * @return  是否以指定字符串结尾
     */
    private static boolean endWith(final @Nullable CharSequence str, final @Nullable CharSequence suffix, boolean ignoreCase, boolean ignoreEquals) {
        if (null == str || null == suffix) {
            if (ignoreEquals) {
                return false;
            }
            return null == str && null == suffix;
        }

        final int strOffset = str.length() - suffix.length();
        boolean isEndWith = str.toString()
                .regionMatches(ignoreCase, strOffset, suffix.toString(), 0, suffix.length());

        if (isEndWith) {
            return (!ignoreEquals) || (!equals(str, suffix, ignoreCase));
        }
        return false;
    }


    /**
     * 去掉指定前缀
     *
     * @param   str
     *          字符串
     *
     * @param   prefix
     *          前缀
     *
     * @return  切掉后的字符串，若不以 prefix 开头，返回原字符串
     */
    public static String removePrefix(final @Nullable CharSequence str, final @Nullable CharSequence prefix) {
        if (isEmpty(str) || isEmpty(prefix)) {
            return str(str);
        }
        String str2 = str.toString();
        String prefix2 = prefix.toString();
        if (str2.startsWith(prefix2)) {
            return str.subSequence(prefix.length(), str.length()).toString();
        }
        return str2; // 若前缀不是 prefix，返回原字符串
    }


    /**
     * 返回第一个非空串元素，{@code null} 和空串 {@code ""} 都会跳过
     *
     * @param   strs
     *          多个元素
     *
     * @param   <T>
     *          元素类型
     *
     * @return  第一个非空串元素，如果给定的数组为空或者元素都为 {@code null} 或空串，返回{@code null}
     */
    @SuppressWarnings("unchecked")
    public static <T extends CharSequence> T firstNonNull(T... strs) {
        if (ArrayUtils.isNotEmpty(strs)) {
            for (T str : strs) {
                if (isNotEmpty(str)) {
                    return str;
                }
            }
        }
        return null;
    }

}