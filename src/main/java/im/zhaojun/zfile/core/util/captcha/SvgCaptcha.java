package im.zhaojun.zfile.core.util.captcha;

import cn.hutool.core.util.RandomUtil;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 使用 SVG Path 生成验证码，避免直接读取 text 标签获取答案；不依赖 AWT，可用于 Native Image。
 *
 * @author zhaojun
 */
public class SvgCaptcha {

    /**
     * 默认验证码字符集，排除容易混淆的字符。
     */
    private static final String DEFAULT_CHAR_SET = "3479ACEFHJKMNPRTWXY";

    private static final int DEFAULT_DOT_COUNT = 30;

    /**
     * 字符 SVG Path 映射表（基于 20x28 的基准尺寸）
     */
    private static final Map<Character, String> CHAR_PATHS = new HashMap<>();

    static {
        // 数字（保留 3, 4, 7, 9）
        CHAR_PATHS.put('3', "M4,2 L16,2 L16,10 Q16,14 10,14 Q16,14 16,18 L16,26 Q16,26 10,26 L4,26");
        CHAR_PATHS.put('4', "M4,2 L4,14 L16,14 M12,2 L12,26");
        CHAR_PATHS.put('7', "M4,2 L16,2 L10,26");
        CHAR_PATHS.put('9', "M16,14 Q16,14 10,14 Q4,14 4,8 Q4,2 10,2 Q16,2 16,8 L16,14 Q16,26 6,26");

        // 字母（保留 A, C, E, F, H, J, K, M, N, P, R, T, W, X, Y）
        CHAR_PATHS.put('A', "M2,26 L10,2 L18,26 M5,18 L15,18");
        CHAR_PATHS.put('C', "M16,6 Q16,2 10,2 Q4,2 4,14 Q4,26 10,26 Q16,26 16,22");
        CHAR_PATHS.put('E', "M16,2 L4,2 L4,26 L16,26 M4,14 L12,14");
        CHAR_PATHS.put('F', "M16,2 L4,2 L4,26 M4,14 L12,14");
        CHAR_PATHS.put('H', "M4,2 L4,26 M16,2 L16,26 M4,14 L16,14");
        CHAR_PATHS.put('J', "M16,2 L16,20 Q16,26 10,26 Q4,26 4,20");
        CHAR_PATHS.put('K', "M4,2 L4,26 M16,2 L4,14 L16,26");
        CHAR_PATHS.put('M', "M4,26 L4,2 L10,14 L16,2 L16,26");
        CHAR_PATHS.put('N', "M4,26 L4,2 L16,26 L16,2");
        CHAR_PATHS.put('P', "M4,26 L4,2 L12,2 Q18,2 18,8 Q18,14 12,14 L4,14");
        CHAR_PATHS.put('R', "M4,26 L4,2 L12,2 Q18,2 18,8 Q18,14 12,14 L4,14 M10,14 L16,26");
        CHAR_PATHS.put('T', "M2,2 L18,2 M10,2 L10,26");
        CHAR_PATHS.put('W', "M2,2 L6,26 L10,14 L14,26 L18,2");
        CHAR_PATHS.put('X', "M4,2 L16,26 M16,2 L4,26");
        CHAR_PATHS.put('Y', "M4,2 L10,14 L16,2 M10,14 L10,26");
    }

    private final int width;

    private final int height;

    private final int codeLength;

    private final int lineCount;

    private final int dotCount;

    private final String code;

    /**
     * 使用指定参数创建验证码生成器
     *
     * @param   width
     *          图片宽度
     *
     * @param   height
     *          图片高度
     *
     * @param   codeLength
     *          验证码字符数
     *
     * @param   lineCount
     *          干扰线数量
     *
     * @param   dotCount
     *          干扰点数量
     */
    public SvgCaptcha(int width, int height, int codeLength, int lineCount, int dotCount) {
        this.width = width;
        this.height = height;
        this.codeLength = codeLength;
        this.lineCount = lineCount;
        this.dotCount = dotCount;
        this.code = generateCode();
    }

    /**
     * 生成随机验证码字符串
     *
     * @return  随机验证码
     */
    private String generateCode() {
        return RandomUtil.randomString(DEFAULT_CHAR_SET, codeLength);
    }

    /**
     * 获取验证码字符串
     *
     * @return  验证码
     */
    public String getCode() {
        return code;
    }

    /**
     * 生成 SVG 字符串
     *
     * @return  SVG 格式的验证码图片
     */
    public String generateSvg() {
        StringBuilder svg = new StringBuilder();

        // SVG 头部
        svg.append(String.format("<svg xmlns='http://www.w3.org/2000/svg' width='%d' height='%d'>", width, height));

        // 背景渐变
        svg.append("<defs>");
        svg.append("<linearGradient id='bg' x1='0%' y1='0%' x2='100%' y2='100%'>");
        svg.append(String.format("<stop offset='0%%' style='stop-color:%s'/>", randomLightColor()));
        svg.append(String.format("<stop offset='100%%' style='stop-color:%s'/>", randomLightColor()));
        svg.append("</linearGradient>");
        svg.append("</defs>");

        // 背景矩形
        svg.append(String.format("<rect width='%d' height='%d' fill='url(#bg)'/>", width, height));

        // 干扰线（贝塞尔曲线）
        for (int i = 0; i < lineCount; i++) {
            svg.append(generateCurveLine());
        }

        // 干扰点
        for (int i = 0; i < dotCount; i++) {
            svg.append(generateDot());
        }

        // 绘制验证码字符（使用 Path）
        int charWidth = width / (codeLength + 1);
        int startX = charWidth / 2;
        for (int i = 0; i < code.length(); i++) {
            char c = code.charAt(i);
            int x = startX + i * charWidth - 10;
            int y = (height - 28) / 2 + RandomUtil.randomInt(-3, 3);
            int rotate = RandomUtil.randomInt(-20, 20);
            String color = randomDarkColor();

            // 缩放因子
            double scale = 0.9 + RandomUtil.randomDouble() * 0.3;

            svg.append(generateCharPath(c, x, y, rotate, scale, color));
        }

        svg.append("</svg>");
        return svg.toString();
    }

    /**
     * 匹配 path 中数字的正则（包括负数和小数）
     */
    private static final Pattern NUMBER_PATTERN = Pattern.compile("-?\\d+(\\.\\d+)?");

    /**
     * 生成单个字符的 SVG Path（带动态变形）
     *
     * @param   c
     *          字符
     *
     * @param   x
     *          X 坐标
     *
     * @param   y
     *          Y 坐标
     *
     * @param   rotate
     *          旋转角度
     *
     * @param   scale
     *          缩放比例
     *
     * @param   color
     *          颜色
     *
     * @return  SVG path 元素
     */
    private String generateCharPath(char c, int x, int y, int rotate, double scale, String color) {
        String pathData = CHAR_PATHS.get(c);
        if (pathData == null) {
            return "";
        }

        // 对路径坐标进行随机变形，防止模式匹配
        String morphedPath = morphPath(pathData);

        int centerX = x + 10;
        int centerY = y + 14;

        return String.format(
                "<path d='%s' fill='none' stroke='%s' stroke-width='%.1f' stroke-linecap='round' stroke-linejoin='round' " +
                        "transform='translate(%d,%d) rotate(%d,%d,%d) scale(%.2f)'/>",
                morphedPath, color, 2.5 / scale, x, y, rotate, centerX - x, centerY - y, scale);
    }

    /**
     * 随机偏移字符路径坐标，降低按固定 CHAR_PATHS 匹配验证码的可能。
     *
     * @param   pathData
     *          原始 path 数据
     *
     * @return  变形后的 path 数据
     */
    private String morphPath(String pathData) {
        Matcher matcher = NUMBER_PATTERN.matcher(pathData);
        StringBuilder result = new StringBuilder();

        while (matcher.find()) {
            String numStr = matcher.group();
            double num = Double.parseDouble(numStr);
            // 添加 -2 到 +2 的随机偏移
            double offset = RandomUtil.randomDouble(-2, 2);
            double morphed = num + offset;
            // 保留一位小数，避免过长
            matcher.appendReplacement(result, String.format("%.1f", morphed));
        }
        matcher.appendTail(result);

        return result.toString();
    }

    /**
     * 生成贝塞尔曲线干扰线
     *
     * @return  SVG path 元素
     */
    private String generateCurveLine() {
        int x1 = RandomUtil.randomInt(0, width / 3);
        int y1 = RandomUtil.randomInt(0, height);
        int x2 = RandomUtil.randomInt(width / 3, width * 2 / 3);
        int y2 = RandomUtil.randomInt(0, height);
        int x3 = RandomUtil.randomInt(width * 2 / 3, width);
        int y3 = RandomUtil.randomInt(0, height);

        return String.format(
                "<path d='M%d,%d Q%d,%d %d,%d' stroke='%s' stroke-width='%d' fill='none' opacity='0.5'/>",
                x1, y1, x2, y2, x3, y3,
                randomMidColor(),
                RandomUtil.randomInt(1, 3));
    }

    /**
     * 生成干扰点
     *
     * @return  SVG circle 元素
     */
    private String generateDot() {
        int x = RandomUtil.randomInt(0, width);
        int y = RandomUtil.randomInt(0, height);
        int r = RandomUtil.randomInt(1, 3);

        return String.format(
                "<circle cx='%d' cy='%d' r='%d' fill='%s' opacity='0.5'/>",
                x, y, r, randomMidColor());
    }

    /**
     * 生成随机深色（用于文字）
     *
     * @return  十六进制颜色值
     */
    private String randomDarkColor() {
        return String.format("#%02x%02x%02x",
                RandomUtil.randomInt(0, 100),
                RandomUtil.randomInt(0, 100),
                RandomUtil.randomInt(0, 100));
    }

    /**
     * 生成随机中等颜色（用于干扰线/点）
     *
     * @return  十六进制颜色值
     */
    private String randomMidColor() {
        return String.format("#%02x%02x%02x",
                RandomUtil.randomInt(80, 180),
                RandomUtil.randomInt(80, 180),
                RandomUtil.randomInt(80, 180));
    }

    /**
     * 生成随机浅色（用于背景）
     *
     * @return  十六进制颜色值
     */
    private String randomLightColor() {
        return String.format("#%02x%02x%02x",
                RandomUtil.randomInt(220, 255),
                RandomUtil.randomInt(220, 255),
                RandomUtil.randomInt(220, 255));
    }

    /**
     * 获取 Base64 编码的 Data URI
     *
     * @return  data:image/svg+xml;base64,xxx 格式的字符串
     */
    public String getImageBase64Data() {
        String svg = generateSvg();
        String base64 = Base64.getEncoder().encodeToString(svg.getBytes(StandardCharsets.UTF_8));
        return "data:image/svg+xml;base64," + base64;
    }

    /**
     * 创建指定参数的 SVG 验证码
     *
     * @param   width
     *          宽度
     *
     * @param   height
     *          高度
     *
     * @param   codeLength
     *          验证码长度
     *
     * @param   lineCount
     *          干扰线数量
     *
     * @return  SvgCaptcha 实例
     */
    public static SvgCaptcha create(int width, int height, int codeLength, int lineCount) {
        return new SvgCaptcha(width, height, codeLength, lineCount, DEFAULT_DOT_COUNT);
    }

}