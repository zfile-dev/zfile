package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 解析新用户模板中的根路径变量。
 */
@Service
public class UserStorageRootPathResolver {

    static final Pattern VARIABLE_PATTERN = Pattern.compile("\\$\\{([^{}]*)}");

    /** 支持的根路径变量，与 {@link #resolve(String, Integer, LocalDate)} 的替换分支一一对应。 */
    static final Set<String> VARIABLES = Set.of("userId", "username", "year", "month", "day");

    @Resource
    private UserQueryService userQueryService;

    /**
     * 解析根路径：新用户模板（{@link UserConstant#NEW_USER_TEMPLATE_ID}）按当前日期和用户信息替换
     * ${userId}、${username}、${year}、${month}、${day}；其他用户原样返回；模板为空时返回 "/"。
     */
    public String resolve(String template, Integer userId) {
        if (StringUtils.isEmpty(template)) {
            return "/";
        }
        if (!UserConstant.NEW_USER_TEMPLATE_ID.equals(userId)) {
            return template;
        }
        return resolveTemplate(template, userId);
    }

    public String resolveTemplate(String template, Integer userId) {
        return resolve(template, userId, LocalDate.now());
    }

    String resolve(String template, Integer userId, LocalDate date) {
        Matcher matcher = VARIABLE_PATTERN.matcher(template);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String value = switch (matcher.group(1)) {
                case "userId" -> userId.toString();
                case "username" -> userQueryService.getById(userId).getUsername();
                case "year" -> Integer.toString(date.getYear());
                case "month" -> String.format(Locale.ROOT, "%02d", date.getMonthValue());
                case "day" -> String.format(Locale.ROOT, "%02d", date.getDayOfMonth());
                default -> throw new IllegalStateException("未校验的用户目录变量: " + matcher.group(1));
            };
            matcher.appendReplacement(result, Matcher.quoteReplacement(value));
        }
        matcher.appendTail(result);
        return result.toString();
    }

}