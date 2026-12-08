package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.PatternMatcherUtils;
import im.zhaojun.zfile.core.util.RuleEffectiveTimeUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.function.Function;

/**
 * 存储源目录规则（文件过滤、目录文档、文件夹密码）的表达式校验与匹配，访问时的判断和规则预览共用。
 *
 * <p>只有处于生效区间且表达式非空的规则参与匹配。表达式无法匹配时抛出异常，而不是跳过该规则或视为命中：
 * 跳过会让写错的过滤或密码规则所保护的路径直接可见、可访问；视为命中则只会得到“无权限”“禁止下载”这类
 * 与真实原因无关的提示。抛错使本次请求失败并把表达式带给调用方，直到管理员修正规则；错误日志保留原始异常供排查。</p>
 *
 * @author zhaojun
 */
@Slf4j
public final class StorageRuleMatcher {

    private StorageRuleMatcher() {
    }

    /**
     * 参与匹配的规则字段。
     */
    public interface Rule {

        String getExpression();

        Date getEffectiveStartTime();

        Date getEffectiveEndTime();

    }

    /**
     * 保存前校验规则表达式能否编译，任一条不合法即拒绝整批；表达式为空的规则不参与匹配，校验时同样跳过。
     *
     * @param   rules
     *          规则列表
     *
     * @param   ruleName
     *          错误消息中的规则名称，如“过滤规则”
     *
     * @throws  BizException
     *          表达式不合法，错误码 {@link ErrorCode#BIZ_BAD_REQUEST}，消息包含规则序号和表达式
     */
    public static void validateExpressions(List<? extends Rule> rules, String ruleName) {
        for (int i = 0; i < rules.size(); i++) {
            Rule rule = rules.get(i);
            String expression = rule == null ? null : rule.getExpression();
            if (StringUtils.isEmpty(expression)) {
                continue;
            }
            try {
                PatternMatcherUtils.validateGlobPattern(expression);
            } catch (IllegalArgumentException e) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "第 " + (i + 1) + " 条" + ruleName + e.getMessage(), e);
            }
        }
    }

    /**
     * 返回在指定时间点生效且命中路径的第一条规则的下标。
     *
     * @param   rules
     *          规则列表，null 元素视为不匹配
     *
     * @param   pathOf
     *          规则对应的待匹配路径，只对参与匹配的规则调用
     *
     * @param   at
     *          判断规则是否生效的时间点
     *
     * @param   ruleName
     *          错误消息中的规则名称，如“存储源 1 的密码规则”
     *
     * @return  命中规则的下标；没有命中时返回 -1
     *
     * @throws  BizException
     *          表达式不合法或路径无法解析，错误码 {@link ErrorCode#SYSTEM_ERROR}，消息包含规则名称和表达式
     */
    public static <T extends Rule> int firstMatchIndex(List<T> rules, Function<? super T, String> pathOf, Date at,
                                                       String ruleName) {
        if (rules == null) {
            return -1;
        }
        for (int i = 0; i < rules.size(); i++) {
            if (matches(rules.get(i), pathOf, at, ruleName)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 返回在指定时间点生效且命中路径的全部规则的下标。
     *
     * @param   rules
     *          规则列表，null 元素视为不匹配
     *
     * @param   path
     *          待匹配路径
     *
     * @param   at
     *          判断规则是否生效的时间点
     *
     * @param   ruleName
     *          错误消息中的规则名称，如“过滤规则”
     *
     * @return  命中规则的下标，按列表顺序
     *
     * @throws  BizException
     *          表达式不合法或路径无法解析，错误码 {@link ErrorCode#SYSTEM_ERROR}，消息包含规则名称和表达式
     */
    public static List<Integer> matchedIndexes(List<? extends Rule> rules, String path, Date at, String ruleName) {
        List<Integer> result = new ArrayList<>();
        if (rules == null) {
            return result;
        }
        for (int i = 0; i < rules.size(); i++) {
            if (matches(rules.get(i), rule -> path, at, ruleName)) {
                result.add(i);
            }
        }
        return result;
    }

    private static <T extends Rule> boolean matches(T rule, Function<? super T, String> pathOf, Date at, String ruleName) {
        if (rule == null || StringUtils.isEmpty(rule.getExpression())
                || !RuleEffectiveTimeUtils.isWithinEffectiveRange(rule.getEffectiveStartTime(), rule.getEffectiveEndTime(), at)) {
            return false;
        }
        String expression = rule.getExpression();
        String path = pathOf.apply(rule);
        try {
            return PatternMatcherUtils.testCompatibilityGlobPattern(expression, path);
        } catch (RuntimeException e) {
            log.error("{}匹配出现异常，表达式: {}, 待匹配路径: {}", ruleName, expression, path, e);
            throw new BizException(ErrorCode.SYSTEM_ERROR,
                    ruleName + "表达式 " + expression + " 无法匹配, 请管理员检查规则配置", e);
        }
    }

}