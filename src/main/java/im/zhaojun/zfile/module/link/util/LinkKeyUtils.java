package im.zhaojun.zfile.module.link.util;

import im.zhaojun.zfile.core.util.StringUtils;

import java.util.regex.Pattern;

/**
 * 短链与分享链接 key 的格式规则及短链、路径直链地址拼接工具类。
 *
 * @author zhaojun
 */
public final class LinkKeyUtils {

    /**
     * 自定义短链 key 与自定义分享 key 共用的格式：仅允许字母、数字、下划线和短横线，长度 3-8。
     */
    private static final Pattern CUSTOM_KEY_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{3,8}$");

    private LinkKeyUtils() {
    }

    /**
     * 判断自定义 key 是否符合格式要求。
     *
     * @param   customKey
     *          自定义 key
     * @return  是否符合格式
     */
    public static boolean isValidCustomKey(String customKey) {
        return customKey != null && CUSTOM_KEY_PATTERN.matcher(customKey).matches();
    }

    /**
     * 构建短链访问地址。
     *
     * @param   serverAddress
     *          后端访问地址
     * @param   shortKey
     *          短链 key
     * @return  完整短链地址
     */
    public static String buildShortLinkUrl(String serverAddress, String shortKey) {
        return StringUtils.removeDuplicateSlashes(serverAddress + "/s/" + shortKey);
    }

    /**
     * 构建路径直链访问地址。文件路径按路径段编码，否则文件名中的 {@code #}、{@code ?}、{@code %} 等字符
     * 会被浏览器当作锚点、查询参数或转义序列，链接指向错误的文件。
     *
     * @param   serverAddress
     *          后端访问地址
     * @param   directLinkPrefix
     *          直链前缀
     * @param   storageKey
     *          存储源 key
     * @param   filePath
     *          文件在存储源中的完整路径，未编码
     * @return  完整路径直链地址
     */
    public static String buildPathLinkUrl(String serverAddress, String directLinkPrefix, String storageKey,
                                          String filePath) {
        return StringUtils.concat(serverAddress, directLinkPrefix, storageKey,
                StringUtils.encodeAllIgnoreSlashes(filePath));
    }

}