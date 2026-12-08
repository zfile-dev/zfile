package im.zhaojun.zfile.core.util.matcher;

import cn.hutool.core.util.StrUtil;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.StringUtils;

import java.util.regex.Pattern;

/**
 * 规则装配器共用的匹配目标校验与 Glob 结构判断，存储源规则与密码规则装配器以此生成同一形态的 canonical 表达式。
 * 校验失败的异常文案以构造时传入的规则名称开头，调用方据此区分规则类型。
 *
 * @author zhaojun
 */
public final class RuleGlobSupport {

    public static final String ROOT_PATH = "/";

    public static final String FIRST_LEVEL_SUFFIX = "/*";

    public static final String FIRST_LEVEL_GROUP_SUFFIX = "{,/*}";

    public static final String ROOT_AND_CHILDREN = "/{,*}";

    public static final String DESCENDANTS_SUFFIX = "/**";

    public static final String DESCENDANTS_SUFFIX_WITH_SLASH = "/**/";

    /**
     * 文件夹名称关键字表达式，兼容早期以 "/**" 开头与当前以 "/{,**" 开头两种生成形式。
     */
    public static final Pattern FOLDER_NAME_CONTAINS_PATTERN = Pattern.compile("^/(?:\\*\\*/|\\{,\\*\\*/\\})\\*([^/*?{}\\[\\]]+)\\*/\\*\\*$");

    private final String ruleName;

    /**
     * @param   ruleName
     *          异常文案前缀，如 "规则"、"密码规则"
     */
    public RuleGlobSupport(String ruleName) {
        this.ruleName = ruleName;
    }


    /**
     * 规范化必填的匹配目标路径。
     *
     * @param   path
     *          匹配目标路径
     *
     * @param   matchModeValue
     *          匹配模式值，用于异常文案
     *
     * @return  规范化后的绝对路径
     *
     * @throws  BizException
     *          path 为空白时抛出
     */
    public String normalizePathRequired(String path, String matchModeValue) {
        if (StringUtils.isBlank(path)) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, ruleName + "匹配目标不能为空, matchMode: " + matchModeValue);
        }
        return StringUtils.normalizeAbsolutePath(path);
    }


    /**
     * 校验文件夹名称关键字：去除首尾空白后不能为空，且不能含 / 或任何 Glob 元字符，否则拼入表达式会改变匹配范围。
     *
     * @param   keyword
     *          文件夹名称关键字
     *
     * @return  去除首尾空白后的关键字
     *
     * @throws  BizException
     *          关键字为空白或含特殊字符时抛出
     */
    public String validateKeyword(String keyword) {
        keyword = StringUtils.trim(keyword);
        if (StringUtils.isBlank(keyword)) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, ruleName + "文件夹名称关键字不能为空");
        }

        if (StringUtils.contains(keyword, ROOT_PATH)
                || StringUtils.contains(keyword, "*")
                || containsComplexGlobToken(keyword)) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, ruleName + "文件夹名称关键字不能包含 Glob 特殊字符: " + keyword);
        }

        return keyword;
    }


    /**
     * 取自定义 Glob 表达式：优先 expression，其次 matchTarget。
     *
     * @param   expression
     *          自定义 Glob 表达式
     *
     * @param   matchTarget
     *          匹配目标，作为 expression 为空白时的备选
     *
     * @return  第一个非空白值
     *
     * @throws  BizException
     *          两者均为空白时抛出
     */
    public String requireCustomGlob(String expression, String matchTarget) {
        String customGlob = StrUtil.firstNonBlank(expression, matchTarget);
        if (customGlob == null) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "自定义 Glob 表达式不能为空");
        }
        return customGlob;
    }


    /**
     * 是否含 * 以外的 Glob 元字符（?、{、}、[、]），含有时表达式无法还原为单一匹配模式。
     *
     * @param   expression
     *          Glob 表达式
     *
     * @return  是否含复杂 Glob 元字符
     */
    public static boolean containsComplexGlobToken(String expression) {
        return StringUtils.contains(expression, "?")
                || StringUtils.contains(expression, "{")
                || StringUtils.contains(expression, "}")
                || StringUtils.contains(expression, "[")
                || StringUtils.contains(expression, "]");
    }


    /**
     * 是否在非末尾位置出现 **；末尾的 {@value #DESCENDANTS_SUFFIX} 或 {@value #DESCENDANTS_SUFFIX_WITH_SLASH}
     * 对应所有子级模式，其余位置的 ** 只能作为自定义 Glob。
     *
     * @param   expression
     *          Glob 表达式
     *
     * @return  是否含非末尾的 **
     */
    public static boolean containsMidDoubleStar(String expression) {
        return StringUtils.contains(expression, "**")
                && !StringUtils.endWith(expression, DESCENDANTS_SUFFIX)
                && !StringUtils.endWith(expression, DESCENDANTS_SUFFIX_WITH_SLASH);
    }

}