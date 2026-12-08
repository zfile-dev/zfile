package im.zhaojun.zfile.core.util;

import im.zhaojun.zfile.core.util.ExcelExportUtils.Column;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipFile;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("ExcelExportUtils xlsx 导出")
class ExcelExportUtilsTest {

    @TempDir
    private Path tempDir;

    private record Row(String name, Integer count) {
    }

    @Test
    @DisplayName("首行按列定义写表头和列宽，之后每条记录一行；数字写为数值单元格，null 留空")
    void write_shouldWriteHeaderAndRowsByColumns() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        List<Column<Row>> columns = List.of(new Column<>("名称", 12, Row::name), new Column<>("次数", 8, Row::count));

        ExcelExportUtils.write(response, "统计", columns, List.of(new Row("a", 3), new Row(null, 5)));

        assertEquals(MediaType.APPLICATION_OCTET_STREAM_VALUE, response.getContentType());
        Path file = Files.write(tempDir.resolve("export.xlsx"), response.getContentAsByteArray());
        try (ZipFile zip = new ZipFile(file.toFile())) {
            Element sheet = (Element) parse(zip, "xl/workbook.xml").getElementsByTagName("sheet").item(0);
            assertEquals("统计", sheet.getAttribute("name"));

            Document worksheet = parse(zip, "xl/worksheets/sheet1.xml");
            List<String> widths = new ArrayList<>();
            NodeList cols = worksheet.getElementsByTagName("col");
            for (int i = 0; i < cols.getLength(); i++) {
                widths.add(((Element) cols.item(i)).getAttribute("width"));
            }
            assertEquals(List.of("12.0", "8.0"), widths);
            assertEquals(List.of(
                    List.of("A1=s:名称", "B1=s:次数"),
                    List.of("A2=s:a", "B2=n:3"),
                    List.of("B3=n:5")), rows(worksheet, sharedStrings(zip)));
        }
    }

    /**
     * 每个单元格表示为「坐标=类型:值」，字符串单元格的值从共享字符串表取出。
     */
    private List<List<String>> rows(Document worksheet, List<String> sharedStrings) {
        List<List<String>> rows = new ArrayList<>();
        NodeList rowNodes = worksheet.getElementsByTagName("row");
        for (int i = 0; i < rowNodes.getLength(); i++) {
            List<String> cells = new ArrayList<>();
            NodeList cellNodes = ((Element) rowNodes.item(i)).getElementsByTagName("c");
            for (int j = 0; j < cellNodes.getLength(); j++) {
                Element cell = (Element) cellNodes.item(j);
                String type = cell.getAttribute("t");
                String value = cell.getElementsByTagName("v").item(0).getTextContent();
                cells.add(cell.getAttribute("r") + "=" + type + ":"
                        + ("s".equals(type) ? sharedStrings.get(Integer.parseInt(value)) : value));
            }
            rows.add(cells);
        }
        return rows;
    }

    private List<String> sharedStrings(ZipFile zip) throws Exception {
        List<String> strings = new ArrayList<>();
        NodeList items = parse(zip, "xl/sharedStrings.xml").getElementsByTagName("si");
        for (int i = 0; i < items.getLength(); i++) {
            strings.add(items.item(i).getTextContent());
        }
        return strings;
    }

    private Document parse(ZipFile zip, String entryName) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        try (InputStream inputStream = zip.getInputStream(zip.getEntry(entryName))) {
            return factory.newDocumentBuilder().parse(inputStream);
        }
    }

}