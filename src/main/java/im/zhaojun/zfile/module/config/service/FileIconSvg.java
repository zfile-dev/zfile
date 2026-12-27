package im.zhaojun.zfile.module.config.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** 只输出静态图形子集。上传的 XML 不直接作为同源资源返回。 */
final class FileIconSvg {

    private static final int LIMIT = 256 * 1024;

    private static final String NS = "http://www.w3.org/2000/svg";

    private static final Set<String> ELEMENTS = Set.of("g", "path", "rect", "circle", "ellipse", "line", "polyline",
            "polygon", "defs", "linearGradient", "radialGradient", "stop", "title", "desc", "text", "clipPath");

    private static final Set<String> ATTRIBUTES = Set.of("viewBox", "preserveAspectRatio", "width", "height", "x", "y",
            "cx", "cy", "r", "rx", "ry", "x1", "x2", "y1", "y2", "points", "d", "transform", "id", "opacity",
            "fill-rule", "clip-rule", "clipPathUnits", "fill-opacity", "stroke-opacity", "stroke-width",
            "stroke-linejoin", "stroke-linecap", "stroke-dasharray", "stroke-dashoffset", "stroke-miterlimit",
            "gradientUnits", "gradientTransform", "spreadMethod", "fx", "fy", "offset", "stop-opacity",
            "font-family", "font-weight", "font-size", "text-anchor", "vector-effect");

    private static final Set<String> THEMED = Set.of("fill", "stroke", "stop-color", "color", "display");

    private static final Pattern PAINT = Pattern.compile("#[0-9a-fA-F]{3,8}|[a-zA-Z]+|(?:rgb|hsl)a?\\([0-9.% ,/+-]+\\)");

    private static final Pattern LOCAL = Pattern.compile("url\\(#[A-Za-z_][A-Za-z0-9_.-]*\\)");

    private static final Pattern VALUE = Pattern.compile("[a-zA-Z0-9_.,% ()+\\-]*");

    private FileIconSvg() {
    }

    static byte[] read(InputStream input) throws IOException {
        byte[] bytes = input.readNBytes(LIMIT + 1);
        if (bytes.length > LIMIT) {
            throw new BizException(ErrorCode.BIZ_FILE_ICON_TOO_LARGE);
        }
        return render(bytes, false);
    }

    static byte[] render(byte[] bytes, boolean dark) {
        var factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(javax.xml.XMLConstants.ACCESS_EXTERNAL_DTD, "");
        try {
            var xml = factory.createXMLStreamReader(new ByteArrayInputStream(bytes), "UTF-8");
            try {
                return serialize(xml, dark);
            } finally {
                xml.close();
            }
        } catch (XMLStreamException e) {
            throw new BizException(ErrorCode.BIZ_FILE_ICON_INVALID, "无法解析 SVG，请检查 XML 格式", e);
        }
    }

    private static byte[] serialize(XMLStreamReader xml, boolean dark) throws XMLStreamException {
        StringBuilder output = new StringBuilder();
        int depth = 0;
        int count = 0;
        boolean shape = false;
        while (xml.hasNext()) {
            switch (xml.next()) {
                case XMLStreamConstants.START_ELEMENT -> {
                    String name = xml.getLocalName();
                    if (++depth > 32 || ++count > 2048 || !NS.equals(xml.getNamespaceURI())
                            || !(depth == 1 ? "svg".equals(name) : ELEMENTS.contains(name))) {
                        throw new BizException(ErrorCode.BIZ_FILE_ICON_INVALID, "不支持的 SVG 元素、命名空间或嵌套深度");
                    }
                    if (Set.of("path", "rect", "circle", "ellipse", "line", "polyline", "polygon", "text").contains(name)) {
                        shape = true;
                    }
                    Map<String, String> attributes = attributes(xml, dark);
                    if (depth == 1) {
                        validateViewBox(attributes.get("viewBox"));
                        attributes.put("xmlns", NS);
                    }
                    output.append('<').append(name);
                    attributes.forEach((key, value) -> output.append(' ').append(key).append("=\"").append(value).append('"'));
                    output.append('>');
                }
                case XMLStreamConstants.END_ELEMENT -> {
                    output.append("</").append(xml.getLocalName()).append('>');
                    depth--;
                }
                case XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA ->
                        output.append(xml.getText().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"));
                case XMLStreamConstants.COMMENT, XMLStreamConstants.END_DOCUMENT -> {
                }
                default -> throw new BizException(ErrorCode.BIZ_FILE_ICON_INVALID, "SVG 不允许包含文档类型、实体或处理指令");
            }
        }
        if (!shape) {
            throw new BizException(ErrorCode.BIZ_FILE_ICON_INVALID, "SVG 缺少图形");
        }
        byte[] result = output.toString().getBytes(StandardCharsets.UTF_8);
        if (result.length > LIMIT) {
            throw new BizException(ErrorCode.BIZ_FILE_ICON_TOO_LARGE);
        }
        return result;
    }

    private static Map<String, String> attributes(XMLStreamReader xml, boolean dark) {
        Map<String, String> result = new LinkedHashMap<>();
        Map<String, String> overrides = new LinkedHashMap<>();
        for (int i = 0; i < xml.getAttributeCount(); i++) {
            String key = xml.getAttributeLocalName(i);
            String value = xml.getAttributeValue(i).trim();
            boolean night = key.startsWith("data-dark-");
            String name = night ? key.substring(10) : key;
            boolean valid = THEMED.contains(name) ? PAINT.matcher(value).matches() || LOCAL.matcher(value).matches()
                    : !night && ("clip-path".equals(name) ? LOCAL.matcher(value).matches()
                    : ATTRIBUTES.contains(name) && VALUE.matcher(value).matches());
            if (xml.getAttributeNamespace(i) != null || !valid) {
                throw new BizException(ErrorCode.BIZ_FILE_ICON_INVALID, "SVG 包含不支持的属性或属性值：" + key);
            }
            if (night && dark) {
                overrides.put(name, value);
            } else {
                result.put(key, value);
            }
        }
        result.putAll(overrides);
        return result;
    }

    private static void validateViewBox(String viewBox) {
        if (viewBox != null) {
            String[] values = viewBox.split("[ ,]+");
            if (values.length == 4) {
                try {
                    for (int i = 0; i < values.length; i++) {
                        double n = Double.parseDouble(values[i]);
                        if (!Double.isFinite(n) || (i >= 2 && n <= 0)) {
                            throw new BizException(ErrorCode.BIZ_FILE_ICON_INVALID, "SVG viewBox 宽高必须为正数");
                        }
                    }
                    return;
                } catch (NumberFormatException e) {
                    throw new BizException(ErrorCode.BIZ_FILE_ICON_INVALID, "SVG viewBox 格式错误", e);
                }
            }
        }
        throw new BizException(ErrorCode.BIZ_FILE_ICON_INVALID, "请指定 SVG viewBox，例如 0 0 24 24");
    }

}