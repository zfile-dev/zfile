package im.zhaojun.zfile.core.util;

import java.nio.file.FileSystems;
import java.nio.file.PathMatcher;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.PatternSyntaxException;

/**
 * 规则表达式工具类
 *
 * @author zhaojun
 */
public class PatternMatcherUtils {

    private static final int MAX_CACHED_PATTERN_COUNT = 1024;

    private static final Map<String, PathMatcher> PATH_MATCHER_MAP = new LinkedHashMap<>(128, 0.75F, true) {

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, PathMatcher> eldest) {
            return size() > MAX_CACHED_PATTERN_COUNT;
        }

    };

    /**
     * 校验 glob 规则表达式能否编译，供规则保存前使用；只检查语法，不写入匹配器缓存。
     *
     * @param   pattern
     *          glob 规则表达式
     *
     * @throws  IllegalArgumentException
     *          表达式不合法，消息包含表达式内容和语法错误说明，原因为 {@link PatternSyntaxException}
     */
    public static void validateGlobPattern(String pattern) {
        try {
            FileSystems.getDefault().getPathMatcher("glob:" + pattern);
        } catch (PatternSyntaxException e) {
            throw new IllegalArgumentException("表达式 " + pattern + " 不合法: " + e.getDescription(), e);
        }
    }


    /**
     * 匹配目录 Glob，兼容 /a/** 匹配 /a 和 /a/；仅支持目录路径。
     *
     * @param   pattern
     *          glob 规则表达式
     *
     * @param   test
     *          匹配内容
     *
     * @return  是否匹配.
     */
    public static boolean testCompatibilityGlobPattern(String pattern, String test) {
        // 如果规则表达式最开始没有 /, 则兼容在最前方加上 /.
        if (!StringUtils.startWith(pattern, StringUtils.SLASH)) {
            pattern = StringUtils.SLASH + pattern;
        }

        // 兼容性处理.
        test = StringUtils.concat(test, StringUtils.SLASH);
        if (StringUtils.endWith(pattern, "/**") || StringUtils.endWith(pattern, "/*")) {
            test += "xxx";
        }
        return testGlobPattern(pattern, test);
    }


    /**
     * 判断 glob 规则表达式与路径是否匹配，规则与路径字面相等时也视为匹配
     *
     * @param   pattern
     *          glob 规则表达式
     *
     * @param   test
     *          测试字符串
     */
    private static boolean testGlobPattern(String pattern, String test) {
        PathMatcher pathMatcher;
        synchronized (PATH_MATCHER_MAP) {
            pathMatcher = PATH_MATCHER_MAP.computeIfAbsent(pattern,
                    key -> FileSystems.getDefault().getPathMatcher("glob:" + key));
        }

        return pathMatcher.matches(Paths.get(test)) || StringUtils.equals(pattern, test);
    }

    static int cachedPatternCount() {
        synchronized (PATH_MATCHER_MAP) {
            return PATH_MATCHER_MAP.size();
        }
    }

    static void clearPatternCache() {
        synchronized (PATH_MATCHER_MAP) {
            PATH_MATCHER_MAP.clear();
        }
    }

}