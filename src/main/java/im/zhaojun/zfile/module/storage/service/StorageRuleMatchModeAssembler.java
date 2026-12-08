package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.matcher.RuleGlobSupport;
import im.zhaojun.zfile.module.filter.model.entity.FilterConfig;
import im.zhaojun.zfile.module.readme.model.entity.ReadmeConfig;
import im.zhaojun.zfile.module.storage.model.enums.StorageRuleMatchModeEnum;
import org.springframework.stereotype.Component;

import java.util.EnumSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static im.zhaojun.zfile.core.util.matcher.RuleGlobSupport.DESCENDANTS_SUFFIX;
import static im.zhaojun.zfile.core.util.matcher.RuleGlobSupport.DESCENDANTS_SUFFIX_WITH_SLASH;
import static im.zhaojun.zfile.core.util.matcher.RuleGlobSupport.FIRST_LEVEL_GROUP_SUFFIX;
import static im.zhaojun.zfile.core.util.matcher.RuleGlobSupport.FIRST_LEVEL_SUFFIX;
import static im.zhaojun.zfile.core.util.matcher.RuleGlobSupport.FOLDER_NAME_CONTAINS_PATTERN;
import static im.zhaojun.zfile.core.util.matcher.RuleGlobSupport.ROOT_AND_CHILDREN;
import static im.zhaojun.zfile.core.util.matcher.RuleGlobSupport.ROOT_PATH;

/**
 * 存储源规则匹配模式组装器，负责匹配模式与 Glob 表达式的转换。
 *
 * @author zhaojun
 */
@Component
public class StorageRuleMatchModeAssembler {

    private static final Pattern FILE_EXTENSION_PATTERN = Pattern.compile("^/?(?:\\*\\*/|\\{,\\*\\*/\\})\\*\\.([^/*?{}\\[\\].]+)$");

    private static final Set<StorageRuleMatchModeEnum> README_MODES = EnumSet.of(
            StorageRuleMatchModeEnum.ROOT_ONLY,
            StorageRuleMatchModeEnum.FOLDER_ONLY,
            StorageRuleMatchModeEnum.FOLDER_AND_CHILDREN,
            StorageRuleMatchModeEnum.FOLDER_AND_DESCENDANTS,
            StorageRuleMatchModeEnum.FOLDER_NAME_CONTAINS,
            StorageRuleMatchModeEnum.CUSTOM_GLOB);

    private static final Set<StorageRuleMatchModeEnum> FILTER_MODES = EnumSet.of(
            StorageRuleMatchModeEnum.FOLDER_ONLY,
            StorageRuleMatchModeEnum.FOLDER_AND_CHILDREN,
            StorageRuleMatchModeEnum.FOLDER_AND_DESCENDANTS,
            StorageRuleMatchModeEnum.FOLDER_NAME_CONTAINS,
            StorageRuleMatchModeEnum.FILE_EXTENSION,
            StorageRuleMatchModeEnum.CUSTOM_GLOB);

    private final RuleGlobSupport ruleGlobSupport = new RuleGlobSupport("规则");


    /**
     * 保存前补齐目录文档规则字段。
     *
     * @param   readmeConfig
     *          目录文档规则配置
     */
    public void fillForPersist(ReadmeConfig readmeConfig) {
        if (readmeConfig == null) {
            return;
        }

        if (readmeConfig.getMatchMode() == null) {
            fillLegacyMetadataOnly(readmeConfig);
            return;
        }

        AssembledRule assembledRule = buildExpression(readmeConfig.getMatchMode(),
                readmeConfig.getMatchTarget(), readmeConfig.getExpression(), README_MODES, "目录文档规则");
        readmeConfig.setExpression(assembledRule.expression());
        readmeConfig.setMatchMode(assembledRule.matchMode());
        readmeConfig.setMatchTarget(assembledRule.matchTarget());
    }


    /**
     * 保存前补齐文件过滤规则字段。
     *
     * @param   filterConfig
     *          文件过滤规则配置
     */
    public void fillForPersist(FilterConfig filterConfig) {
        if (filterConfig == null) {
            return;
        }

        if (filterConfig.getMatchMode() == null) {
            fillLegacyMetadataOnly(filterConfig);
            return;
        }

        AssembledRule assembledRule = buildExpression(filterConfig.getMatchMode(),
                filterConfig.getMatchTarget(), filterConfig.getExpression(), FILTER_MODES, "文件过滤规则");
        filterConfig.setExpression(assembledRule.expression());
        filterConfig.setMatchMode(assembledRule.matchMode());
        filterConfig.setMatchTarget(assembledRule.matchTarget());
    }


    /**
     * 只补齐目录文档历史规则元数据，不改写 expression。
     *
     * @param   readmeConfig
     *          目录文档规则配置
     */
    public void fillLegacyMetadataOnly(ReadmeConfig readmeConfig) {
        if (readmeConfig == null) {
            return;
        }

        RuleMetadata metadata = parseLegacy(readmeConfig.getExpression(), README_MODES);
        readmeConfig.setMatchMode(metadata.matchMode());
        readmeConfig.setMatchTarget(metadata.matchTarget());
    }


    /**
     * 只补齐文件过滤历史规则元数据，不改写 expression。
     *
     * @param   filterConfig
     *          文件过滤规则配置
     */
    public void fillLegacyMetadataOnly(FilterConfig filterConfig) {
        if (filterConfig == null) {
            return;
        }

        RuleMetadata metadata = parseLegacy(filterConfig.getExpression(), FILTER_MODES);
        filterConfig.setMatchMode(metadata.matchMode());
        filterConfig.setMatchTarget(metadata.matchTarget());
    }


    /**
     * 从历史 Glob 表达式推导 UI 匹配模式。
     *
     * @param   expression
     *          历史 Glob 表达式
     *
     * @param   allowedModes
     *          当前模块允许的匹配模式
     *
     * @return  匹配模式元数据
     */
    public RuleMetadata parseLegacy(String expression, Set<StorageRuleMatchModeEnum> allowedModes) {
        if (StringUtils.isBlank(expression)) {
            return customGlob(expression);
        }

        if (StringUtils.equals(expression, ROOT_PATH)) {
            return modeOrCustom(StorageRuleMatchModeEnum.ROOT_ONLY, ROOT_PATH, expression, allowedModes);
        }

        if (StringUtils.equals(expression, ROOT_AND_CHILDREN)) {
            return modeOrCustom(StorageRuleMatchModeEnum.FOLDER_AND_CHILDREN, ROOT_PATH, expression, allowedModes);
        }

        if (StringUtils.endWith(expression, FIRST_LEVEL_GROUP_SUFFIX)) {
            String target = expression.substring(0, expression.length() - FIRST_LEVEL_GROUP_SUFFIX.length());
            if (StringUtils.isNotBlank(target) && !StringUtils.contains(target, "*") && !RuleGlobSupport.containsComplexGlobToken(target)) {
                return modeOrCustom(StorageRuleMatchModeEnum.FOLDER_AND_CHILDREN, StringUtils.normalizeAbsolutePath(target), expression, allowedModes);
            }
            return customGlob(expression);
        }

        Matcher folderNameMatcher = FOLDER_NAME_CONTAINS_PATTERN.matcher(expression);
        if (folderNameMatcher.matches()) {
            return modeOrCustom(StorageRuleMatchModeEnum.FOLDER_NAME_CONTAINS,
                    folderNameMatcher.group(1), expression, allowedModes);
        }

        Matcher extensionMatcher = FILE_EXTENSION_PATTERN.matcher(expression);
        if (extensionMatcher.matches()) {
            return modeOrCustom(StorageRuleMatchModeEnum.FILE_EXTENSION,
                    extensionMatcher.group(1), expression, allowedModes);
        }

        if (RuleGlobSupport.containsComplexGlobToken(expression) || RuleGlobSupport.containsMidDoubleStar(expression)) {
            return customGlob(expression);
        }

        if (StringUtils.endWith(expression, DESCENDANTS_SUFFIX_WITH_SLASH)) {
            String target = expression.substring(0, expression.length() - DESCENDANTS_SUFFIX_WITH_SLASH.length());
            if (!StringUtils.contains(target, "*")) {
                return modeOrCustom(StorageRuleMatchModeEnum.FOLDER_AND_DESCENDANTS,
                        StringUtils.normalizeAbsolutePath(target), expression, allowedModes);
            }
            return customGlob(expression);
        }

        if (StringUtils.endWith(expression, DESCENDANTS_SUFFIX)) {
            String target = expression.substring(0, expression.length() - DESCENDANTS_SUFFIX.length());
            if (!StringUtils.contains(target, "*")) {
                return modeOrCustom(StorageRuleMatchModeEnum.FOLDER_AND_DESCENDANTS,
                        StringUtils.normalizeAbsolutePath(target), expression, allowedModes);
            }
            return customGlob(expression);
        }

        if (StringUtils.endWith(expression, FIRST_LEVEL_SUFFIX)) {
            String target = expression.substring(0, expression.length() - FIRST_LEVEL_SUFFIX.length());
            if (!StringUtils.contains(target, "*")) {
                return modeOrCustom(StorageRuleMatchModeEnum.FOLDER_AND_CHILDREN,
                        StringUtils.normalizeAbsolutePath(target), expression, allowedModes);
            }
            return customGlob(expression);
        }

        if (!StringUtils.contains(expression, "*")) {
            return modeOrCustom(StorageRuleMatchModeEnum.FOLDER_ONLY, StringUtils.normalizeAbsolutePath(expression), expression, allowedModes);
        }

        return customGlob(expression);
    }


    private AssembledRule buildExpression(StorageRuleMatchModeEnum matchMode,
                                          String matchTarget,
                                          String expression,
                                          Set<StorageRuleMatchModeEnum> allowedModes,
                                          String ruleName) {
        if (matchMode == null) {
            RuleMetadata metadata = parseLegacy(expression, allowedModes);
            return new AssembledRule(expression, metadata.matchMode(), metadata.matchTarget());
        }

        if (!allowedModes.contains(matchMode)) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, ruleName + "不支持匹配模式: " + matchMode.getValue());
        }

        RuleMetadata existingMetadata = parseLegacy(expression, allowedModes);
        if (shouldKeepExistingExpression(matchMode, matchTarget, expression, existingMetadata)) {
            return new AssembledRule(expression, existingMetadata.matchMode(), existingMetadata.matchTarget());
        }

        return switch (matchMode) {
            case ROOT_ONLY -> new AssembledRule(ROOT_PATH, StorageRuleMatchModeEnum.ROOT_ONLY, ROOT_PATH);
            case FOLDER_ONLY -> {
                String target = ruleGlobSupport.normalizePathRequired(matchTarget, matchMode.getValue());
                yield new AssembledRule(target, StorageRuleMatchModeEnum.FOLDER_ONLY, target);
            }
            case FOLDER_AND_CHILDREN -> {
                String target = ruleGlobSupport.normalizePathRequired(matchTarget, matchMode.getValue());
                String glob = StringUtils.equals(target, ROOT_PATH) ? ROOT_AND_CHILDREN : target + FIRST_LEVEL_GROUP_SUFFIX;
                yield new AssembledRule(glob, StorageRuleMatchModeEnum.FOLDER_AND_CHILDREN, target);
            }
            case FOLDER_AND_DESCENDANTS -> {
                String target = ruleGlobSupport.normalizePathRequired(matchTarget, matchMode.getValue());
                String glob = StringUtils.equals(target, ROOT_PATH) ? DESCENDANTS_SUFFIX : target + DESCENDANTS_SUFFIX;
                yield new AssembledRule(glob, StorageRuleMatchModeEnum.FOLDER_AND_DESCENDANTS, target);
            }
            case FOLDER_NAME_CONTAINS -> {
                String keyword = ruleGlobSupport.validateKeyword(matchTarget);
                yield new AssembledRule("/{,**/}*" + keyword + "*/**", StorageRuleMatchModeEnum.FOLDER_NAME_CONTAINS, keyword);
            }
            case FILE_EXTENSION -> {
                String extension = validateFileExtension(matchTarget);
                yield new AssembledRule("/{,**/}*." + extension, StorageRuleMatchModeEnum.FILE_EXTENSION, extension);
            }
            case CUSTOM_GLOB -> {
                String customExpression = ruleGlobSupport.requireCustomGlob(expression, matchTarget);
                yield new AssembledRule(customExpression, StorageRuleMatchModeEnum.CUSTOM_GLOB, customExpression);
            }
        };
    }


    private boolean shouldKeepExistingExpression(StorageRuleMatchModeEnum matchMode,
                                                 String matchTarget,
                                                 String expression,
                                                 RuleMetadata existingMetadata) {
        if (StringUtils.isBlank(expression) || existingMetadata.matchMode() != matchMode) {
            return false;
        }

        return switch (matchMode) {
            case ROOT_ONLY, CUSTOM_GLOB -> true;
            case FOLDER_ONLY, FOLDER_AND_DESCENDANTS ->
                    StringUtils.equals(existingMetadata.matchTarget(), ruleGlobSupport.normalizePathRequired(matchTarget, matchMode.getValue()));
            case FOLDER_AND_CHILDREN, FOLDER_NAME_CONTAINS, FILE_EXTENSION -> false;
        };
    }


    private RuleMetadata modeOrCustom(StorageRuleMatchModeEnum matchMode,
                                      String matchTarget,
                                      String expression,
                                      Set<StorageRuleMatchModeEnum> allowedModes) {
        if (!allowedModes.contains(matchMode)) {
            return customGlob(expression);
        }
        return new RuleMetadata(matchMode, matchTarget);
    }


    private RuleMetadata customGlob(String expression) {
        return new RuleMetadata(StorageRuleMatchModeEnum.CUSTOM_GLOB, expression);
    }


    private String validateFileExtension(String extension) {
        extension = StringUtils.trim(extension);
        extension = StringUtils.removePrefix(extension, ".");
        if (StringUtils.isBlank(extension)) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "文件扩展名不能为空");
        }

        if (StringUtils.contains(extension, ROOT_PATH)
                || StringUtils.contains(extension, ".")
                || StringUtils.contains(extension, "*")
                || RuleGlobSupport.containsComplexGlobToken(extension)) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "文件扩展名不能包含特殊字符: " + extension);
        }

        return extension;
    }


    /**
     * 规则元数据。
     *
     * @param   matchMode
     *          匹配模式
     *
     * @param   matchTarget
     *          匹配目标
     */
    public record RuleMetadata(StorageRuleMatchModeEnum matchMode, String matchTarget) {
    }


    /**
     * 组装后的规则。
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
    public record AssembledRule(String expression, StorageRuleMatchModeEnum matchMode, String matchTarget) {
    }

}