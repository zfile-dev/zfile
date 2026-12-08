package im.zhaojun.zfile.core.util.captcha;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class SvgCaptchaTest {

    private static final String DATA_URI_PREFIX = "data:image/svg+xml;base64,";

    private static final int CODE_LENGTH = 4;

    // 只有字符路径带 stroke-linecap；干扰线与干扰点不带该属性，因此可据此统计字符路径数。
    private static int countCharPaths(String svg) {
        return svg.split("stroke-linecap='round'", -1).length - 1;
    }

    @Test
    void testSvgDoesNotExposeCodeAsText() {
        SvgCaptcha captcha = SvgCaptcha.create(200, 45, CODE_LENGTH, 7);
        String base64Data = captcha.getImageBase64Data();

        assertTrue(base64Data.startsWith(DATA_URI_PREFIX));
        String svg = new String(Base64.getDecoder().decode(base64Data.substring(DATA_URI_PREFIX.length())),
                StandardCharsets.UTF_8);

        assertEquals(CODE_LENGTH, captcha.getCode().length());
        assertFalse(svg.contains("<text"), "SVG 不应包含 <text> 标签");
        assertEquals("", svg.replaceAll("<[^>]*>", ""), "SVG 标签之外不应有可读文本");
        assertEquals(CODE_LENGTH, countCharPaths(svg), "每个验证码字符应对应一条 <path>");
    }

    @Test
    void testPathMorphingProducesDifferentResults() {
        SvgCaptcha captcha = SvgCaptcha.create(200, 45, CODE_LENGTH, 7);

        // 同一验证码的每次渲染都会重新随机变形路径坐标与颜色，两次输出完全相同的概率可忽略。
        assertNotEquals(captcha.generateSvg(), captcha.generateSvg());
    }

}