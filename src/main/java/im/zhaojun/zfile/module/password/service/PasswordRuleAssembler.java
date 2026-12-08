package im.zhaojun.zfile.module.password.service;

import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.matcher.RuleGlobSupport;
import im.zhaojun.zfile.module.password.model.entity.PasswordConfig;
import im.zhaojun.zfile.module.password.model.enums.PasswordMatchModeEnum;
import org.springframework.stereotype.Component;

import java.util.regex.Matcher;

import static im.zhaojun.zfile.core.util.matcher.RuleGlobSupport.DESCENDANTS_SUFFIX;
import static im.zhaojun.zfile.core.util.matcher.RuleGlobSupport.DESCENDANTS_SUFFIX_WITH_SLASH;
import static im.zhaojun.zfile.core.util.matcher.RuleGlobSupport.FIRST_LEVEL_GROUP_SUFFIX;
import static im.zhaojun.zfile.core.util.matcher.RuleGlobSupport.FIRST_LEVEL_SUFFIX;
import static im.zhaojun.zfile.core.util.matcher.RuleGlobSupport.FOLDER_NAME_CONTAINS_PATTERN;
import static im.zhaojun.zfile.core.util.matcher.RuleGlobSupport.ROOT_AND_CHILDREN;
import static im.zhaojun.zfile.core.util.matcher.RuleGlobSupport.ROOT_PATH;

/**
 * 密码规则组装器，负责匹配模式与 Glob 表达式的转换。
 *
 * @author zhaojun
 */
@Component
public class PasswordRuleAssembler {

    private final RuleGlobSupport ruleGlobSupport = new RuleGlobSupport("密码规则");


    /**
     * 保存前补齐密码规则字段。
     *
     * @param   passwordConfig
     *          密码规则配置
     */
    public void fillForPersist(PasswordConfig passwordConfig) {
        if (passwordConfig == null) {
            return;
        }

        PasswordMatchModeEnum matchMode = passwordConfig.getMatchMode();
        if (matchMode == null) {
            fillLegacyMetadataOnly(passwordConfig);
            return;
        }

        AssembledRule assembledRule = buildExpression(matchMode, passwordConfig.getMatchTarget(), passwordConfig.getExpression());
        passwordConfig.setExpression(assembledRule.expression());
        passwordConfig.setMatchMode(assembledRule.matchMode());
        passwordConfig.setMatchTarget(assembledRule.matchTarget());
    }


    /**
     * 为未设置匹配模式的旧规则，由 expression 推导 matchMode 与 matchTarget；expression 保持原值。
     *
     * @param   passwordConfig
     *          密码规则配置
     */
    public void fillLegacyMetadataOnly(PasswordConfig passwordConfig) {
        if (passwordConfig == null) {
            return;
        }

        PasswordRuleMetadata metadata = parseLegacy(passwordConfig.getExpression());
        passwordConfig.setMatchMode(metadata.matchMode());
        passwordConfig.setMatchTarget(metadata.matchTarget());
    }


    /**
     * 从历史 Glob 表达式推导 UI 匹配模式。
     *
     * @param   expression
     *          历史 Glob 表达式
     *
     * @return  匹配模式元数据
     */
    public PasswordRuleMetadata parseLegacy(String expression) {
        if (StringUtils.isBlank(expression)) {
            return customGlob(expression);
        }

        if (StringUtils.equals(expression, ROOT_PATH)) {
            return new PasswordRuleMetadata(PasswordMatchModeEnum.ROOT_ONLY, ROOT_PATH);
        }

        if (StringUtils.equals(expression, ROOT_AND_CHILDREN)) {
            return new PasswordRuleMetadata(PasswordMatchModeEnum.FOLDER_AND_CHILDREN, ROOT_PATH);
        }

        if (StringUtils.endWith(expression, FIRST_LEVEL_GROUP_SUFFIX)) {
            String target = expression.substring(0, expression.length() - FIRST_LEVEL_GROUP_SUFFIX.length());
            if (StringUtils.isNotBlank(target) && !StringUtils.contains(target, "*") && !RuleGlobSupport.containsComplexGlobToken(target)) {
                return new PasswordRuleMetadata(PasswordMatchModeEnum.FOLDER_AND_CHILDREN, StringUtils.normalizeAbsolutePath(target));
            }
            return customGlob(expression);
        }

        Matcher folderNameMatcher = FOLDER_NAME_CONTAINS_PATTERN.matcher(expression);
        if (folderNameMatcher.matches()) {
            return new PasswordRuleMetadata(PasswordMatchModeEnum.FOLDER_NAME_CONTAINS, folderNameMatcher.group(1));
        }

        if (RuleGlobSupport.containsComplexGlobToken(expression) || RuleGlobSupport.containsMidDoubleStar(expression)) {
            return customGlob(expression);
        }

        if (StringUtils.endWith(expression, DESCENDANTS_SUFFIX_WITH_SLASH)) {
            String target = expression.substring(0, expression.length() - DESCENDANTS_SUFFIX_WITH_SLASH.length());
            if (!StringUtils.contains(target, "*")) {
                return new PasswordRuleMetadata(PasswordMatchModeEnum.FOLDER_AND_DESCENDANTS, StringUtils.normalizeAbsolutePath(target));
            }
            return customGlob(expression);
        }

        if (StringUtils.endWith(expression, DESCENDANTS_SUFFIX)) {
            String target = expression.substring(0, expression.length() - DESCENDANTS_SUFFIX.length());
            if (!StringUtils.contains(target, "*")) {
                return new PasswordRuleMetadata(PasswordMatchModeEnum.FOLDER_AND_DESCENDANTS, StringUtils.normalizeAbsolutePath(target));
            }
            return customGlob(expression);
        }

        if (StringUtils.endWith(expression, FIRST_LEVEL_SUFFIX)) {
            String target = expression.substring(0, expression.length() - FIRST_LEVEL_SUFFIX.length());
            if (!StringUtils.contains(target, "*")) {
                return new PasswordRuleMetadata(PasswordMatchModeEnum.FOLDER_AND_CHILDREN, StringUtils.normalizeAbsolutePath(target));
            }
            return customGlob(expression);
        }

        if (!StringUtils.contains(expression, "*")) {
            return new PasswordRuleMetadata(PasswordMatchModeEnum.FOLDER_ONLY, StringUtils.normalizeAbsolutePath(expression));
        }

        return customGlob(expression);
    }


    /**
     * 按模式生成 canonical Glob 表达式。
     *
     * @param   matchMode
     *          匹配模式
     *
     * @param   matchTarget
     *          匹配目标
     *
     * @param   expression
     *          自定义 Glob 表达式
     *
     * @return  组装后的规则
     */
    public AssembledRule buildExpression(PasswordMatchModeEnum matchMode, String matchTarget, String expression) {
        if (matchMode == null) {
            PasswordRuleMetadata metadata = parseLegacy(expression);
            return new AssembledRule(expression, metadata.matchMode(), metadata.matchTarget());
        }

        PasswordRuleMetadata existingMetadata = parseLegacy(expression);
        if (shouldKeepExistingExpression(matchMode, matchTarget, expression, existingMetadata)) {
            return new AssembledRule(expression, existingMetadata.matchMode(), existingMetadata.matchTarget());
        }

        return switch (matchMode) {
            case ROOT_ONLY -> new AssembledRule(ROOT_PATH, PasswordMatchModeEnum.ROOT_ONLY, ROOT_PATH);
            case FOLDER_ONLY -> {
                String target = ruleGlobSupport.normalizePathRequired(matchTarget, matchMode.getValue());
                yield new AssembledRule(target, PasswordMatchModeEnum.FOLDER_ONLY, target);
            }
            case FOLDER_AND_CHILDREN -> {
                String target = ruleGlobSupport.normalizePathRequired(matchTarget, matchMode.getValue());
                String glob = StringUtils.equals(target, ROOT_PATH) ? ROOT_AND_CHILDREN : target + FIRST_LEVEL_GROUP_SUFFIX;
                yield new AssembledRule(glob, PasswordMatchModeEnum.FOLDER_AND_CHILDREN, target);
            }
            case FOLDER_AND_DESCENDANTS -> {
                String target = ruleGlobSupport.normalizePathRequired(matchTarget, matchMode.getValue());
                String glob = StringUtils.equals(target, ROOT_PATH) ? DESCENDANTS_SUFFIX : target + DESCENDANTS_SUFFIX;
                yield new AssembledRule(glob, PasswordMatchModeEnum.FOLDER_AND_DESCENDANTS, target);
            }
            case FOLDER_NAME_CONTAINS -> {
                String keyword = ruleGlobSupport.validateKeyword(matchTarget);
                yield new AssembledRule("/{,**/}*" + keyword + "*/**", PasswordMatchModeEnum.FOLDER_NAME_CONTAINS, keyword);
            }
            case CUSTOM_GLOB -> {
                String customExpression = ruleGlobSupport.requireCustomGlob(expression, matchTarget);
                yield new AssembledRule(customExpression, PasswordMatchModeEnum.CUSTOM_GLOB, customExpression);
            }
        };
    }


    private boolean shouldKeepExistingExpression(PasswordMatchModeEnum matchMode,
                                                 String matchTarget,
                                                 String expression,
                                                 PasswordRuleMetadata existingMetadata) {
        if (StringUtils.isBlank(expression) || existingMetadata.matchMode() != matchMode) {
            return false;
        }

        return switch (matchMode) {
            case ROOT_ONLY, CUSTOM_GLOB -> true;
            case FOLDER_ONLY, FOLDER_AND_DESCENDANTS ->
                    StringUtils.equals(existingMetadata.matchTarget(), ruleGlobSupport.normalizePathRequired(matchTarget, matchMode.getValue()));
            case FOLDER_AND_CHILDREN, FOLDER_NAME_CONTAINS -> false;
        };
    }


    private PasswordRuleMetadata customGlob(String expression) {
        return new PasswordRuleMetadata(PasswordMatchModeEnum.CUSTOM_GLOB, expression);
    }


    /**
     * 密码规则元数据。
     *
     * @param   matchMode
     *          匹配模式
     *
     * @param   matchTarget
     *          匹配目标
     */
    public record PasswordRuleMetadata(PasswordMatchModeEnum matchMode, String matchTarget) {
    }


    /**
     * 组装后的密码规则。
     *
     * @param   expression
     *          canonical Glob 表达式
     *
     * @param   matchMode
     *          匹配模式
     *
     * @param   matchTarget
     *          匹配目标
     */
    public record AssembledRule(String expression, PasswordMatchModeEnum matchMode, String matchTarget) {
    }

}