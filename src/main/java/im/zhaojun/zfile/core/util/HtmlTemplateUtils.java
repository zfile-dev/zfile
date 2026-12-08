package im.zhaojun.zfile.core.util;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * HTML 模板渲染工具。
 *
 * @author zhaojun
 */
@Slf4j
public class HtmlTemplateUtils {

    private HtmlTemplateUtils() {
    }

    /**
     * 从 classpath 加载模板文件。
     *
     * @param   templatePath
     *          模板路径
     * @return  模板内容
     */
    public static String loadTemplate(String templatePath) {
        try {
            ClassPathResource resource = new ClassPathResource(templatePath);
            try (InputStream is = resource.getInputStream()) {
                return new String(is.readAllBytes(), StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            log.error("加载 HTML 模板失败, path: {}", templatePath, e);
            throw new IllegalStateException("无法加载 HTML 模板: " + templatePath, e);
        }
    }

    /**
     * 替换模板中的 {@code {{变量名}}} 占位符。
     *
     * @param   template
     *          模板内容
     * @param   variables
     *          变量映射
     * @return  渲染后的内容
     */
    public static String render(String template, Map<String, String> variables) {
        if (variables == null || variables.isEmpty()) {
            return template;
        }

        String result = template;
        for (Map.Entry<String, String> entry : variables.entrySet()) {
            String placeholder = "{{" + entry.getKey() + "}}";
            String value = emptyIfNull(entry.getValue());
            result = result.replace(placeholder, value);
        }
        return result;
    }

    /**
     * 创建模板变量构造器。
     *
     * @return  模板变量构造器
     */
    public static TemplateVariables variables() {
        return new TemplateVariables();
    }

    private static String escapeHtml(String value) {
        return HtmlUtils.htmlEscape(emptyIfNull(value));
    }

    private static String emptyIfNull(String value) {
        return value == null ? "" : value;
    }

    /**
     * 模板变量构造器。
     */
    public static final class TemplateVariables {

        private final Map<String, String> variables = new LinkedHashMap<>();

        private TemplateVariables() {
        }

        /**
         * 添加需进行 HTML 转义的变量。
         *
         * @param   key
         *          变量名
         * @param   value
         *          原始值
         * @return  当前变量构造器
         */
        public TemplateVariables putEscaped(String key, String value) {
            variables.put(key, escapeHtml(value));
            return this;
        }

        /**
         * 添加保留原始 HTML 的变量。
         *
         * @param   key
         *          变量名
         * @param   value
         *          原始值
         * @return  当前变量构造器
         */
        public TemplateVariables putRaw(String key, String value) {
            variables.put(key, emptyIfNull(value));
            return this;
        }

        /**
         * 构建变量映射。
         *
         * @return  变量映射
         */
        public Map<String, String> build() {
            return Map.copyOf(variables);
        }

    }

}