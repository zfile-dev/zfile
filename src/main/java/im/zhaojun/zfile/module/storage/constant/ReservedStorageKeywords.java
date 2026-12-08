package im.zhaojun.zfile.module.storage.constant;

import im.zhaojun.zfile.core.util.StringUtils;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 系统保留路径关键字（不区分大小写）。
 *
 * @author zhaojun
 */
public final class ReservedStorageKeywords {

    /**
     * 根路径动态段最大长度。
     */
    public static final int MAX_PATH_SEGMENT_LENGTH = 64;

    private static final Pattern PATH_SEGMENT_PATTERN = Pattern.compile("^[A-Za-z0-9_-]+$");

    /**
     * 默认直链前缀，数据库初始化配置必须与此值保持一致。
     */
    public static final String DEFAULT_DIRECT_LINK_PREFIX = "directlink";

    /**
     * 站点根路径保留前缀（全部小写存储，比较时统一转小写），这些不可被存储源 key 占用。
     */
    private static final Set<String> RESERVED = Set.of(
            // 后端动态注册（含默认 directLinkPrefix）
            DEFAULT_DIRECT_LINK_PREFIX,
            // 后端 Controller 顶级 RequestMapping
            "api",
            "onedrive",
            "onedirve",
            "gd",
            "sso",
            "pd",
            "s",
            "open115",
            "baidu-netdisk",
            "onlyoffice",
            "user",
            "file",
            "oauth",
            "internal",
            "webdav",
            // 前端 Vue 路由 / 后端跳转目标
            "admin",
            "401",
            "403",
            "404",
            "500",
            "share",
            "install",
            "dev",
            "guest",
            "login",
            "register",
            "favorite",
            "force-change-password",
            "callback"
    );

    private ReservedStorageKeywords() {
    }

    /**
     * 判断给定的路径片段是否为系统保留字。
     *
     * <p>会去除首尾的 {@code /}，并按小写比较。
     *
     * @param   value
     *          待校验的路径片段
     *
     * @return  命中保留字返回 true；空字符串返回 false
     */
    public static boolean isReserved(String value) {
        String normalized = normalize(value);
        if (normalized.isEmpty()) {
            return false;
        }
        return RESERVED.contains(normalized);
    }

    /**
     * 判断给定值是否是可安全用作站点根路径段的单段名称。
     *
     * @param   value
     *          待校验的路径段
     *
     * @return  仅包含字母、数字、下划线或短横线且长度不超过 64 时返回 true
     */
    public static boolean isValidPathSegment(String value) {
        if (StringUtils.isBlank(value)) {
            return false;
        }
        return value.length() <= MAX_PATH_SEGMENT_LENGTH
                && PATH_SEGMENT_PATTERN.matcher(value).matches();
    }

    /**
     * 将路径片段规范化为小写、无首尾斜杠的形式，用于比较或日志展示。
     *
     * @param   value
     *          路径片段原值
     *
     * @return  规范化后的字符串，输入为空时返回空串
     */
    public static String normalize(String value) {
        if (StringUtils.isBlank(value)) {
            return "";
        }
        return StringUtils.trimSlashes(value.trim()).toLowerCase(Locale.ROOT);
    }

}