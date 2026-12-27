package im.zhaojun.zfile.module.mcp.tool;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipInputStream;

final class McpDocumentText {

    private static final int MAX_EXPANDED = 8 * 1024 * 1024;

    private McpDocumentText() {
    }

    static Map<String, Object> extract(byte[] bytes, String format, int maxChars) {
        var parts = new TreeMap<Integer, byte[]>();
        try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            int remaining = MAX_EXPANDED;
            int entries = 0;
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                // 未使用的 ZIP 条目在跳过时也会解压，必须计入同一预算。
                byte[] part = zip.readNBytes(remaining + 1);
                remaining -= part.length;
                if (remaining < 0 || ++entries > 1024) {
                    throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "文档解压超限");
                }
                String name = entry.getName();
                if (format.equals("pptx") && name.matches("ppt/slides/slide[0-9]{1,6}\\.xml")) {
                    parts.put(Integer.parseInt(name.substring("ppt/slides/slide".length(), name.length() - 4)), part);
                } else if (format.equals("docx") && name.equals("word/document.xml")
                        || format.equals("odt") && name.equals("content.xml")) {
                    parts.put(0, part);
                    break;
                }
            }
            if (parts.isEmpty()) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "未找到文档正文");
            }
            var factory = XMLInputFactory.newDefaultFactory();
            factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
            factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
            var text = new StringBuilder();
            for (byte[] part : parts.values()) {
                var xml = factory.createXMLStreamReader(new ByteArrayInputStream(part));
                try {
                    int depth = 0;
                    int capture = -1;
                    while (xml.hasNext()) {
                        int event = xml.next();
                        if (event == XMLStreamConstants.DTD) {
                            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "文档不允许 DTD");
                        }
                        if (event == XMLStreamConstants.START_ELEMENT) {
                            depth++;
                            String tag = xml.getLocalName();
                            if (format.equals("odt") ? tag.equals("p") || tag.equals("h") : tag.equals("t")) {
                                capture = depth;
                            }
                        } else if (event == XMLStreamConstants.END_ELEMENT) {
                            if (capture == depth--) {
                                capture = -1;
                            }
                            if (xml.getLocalName().equals("p") || xml.getLocalName().equals("h")) {
                                text.append('\n');
                            }
                        } else if (xml.isCharacters() && capture >= 0) {
                            text.append(xml.getText());
                        }
                        if (text.length() > maxChars) {
                            int end = Character.isHighSurrogate(text.charAt(maxChars - 1)) ? maxChars - 1 : maxChars;
                            return Map.of("text", text.substring(0, end), "truncated", true);
                        }
                    }
                } finally {
                    xml.close();
                }
            }
            return Map.of("text", text.toString().stripTrailing(), "truncated", false);
        } catch (IOException | XMLStreamException e) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "文档格式无效或已加密", e);
        }
    }

}