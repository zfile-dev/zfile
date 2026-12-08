package im.zhaojun.zfile.module.storage.support.encoding;

import im.zhaojun.zfile.module.storage.model.result.FilenameEncodingDetectResult;
import im.zhaojun.zfile.module.storage.model.result.FilenameEncodingDetectResult.Candidate;
import im.zhaojun.zfile.module.storage.support.encoding.FilenameEncodingDetector.DirectoryLister;
import im.zhaojun.zfile.module.storage.support.encoding.FilenameEncodingDetector.RawEntry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("FilenameEncodingDetector 文件名编码检测")
class FilenameEncodingDetectorTest {

    /**
     * 模拟服务器以 ISO-8859-1 返回的原始文件名.
     */
    private static String raw(String name, String charset) {
        return new String(name.getBytes(Charset.forName(charset)), StandardCharsets.ISO_8859_1);
    }

    private static List<RawEntry> files(String charset, String... names) {
        List<RawEntry> entries = new ArrayList<>();
        for (String name : names) {
            entries.add(new RawEntry(raw(name, charset), false));
        }
        return entries;
    }

    private static DirectoryLister lister(Map<String, List<RawEntry>> tree) {
        return path -> {
            List<RawEntry> entries = tree.get(path);
            if (entries == null) {
                throw new IOException("550 No such directory: " + path);
            }
            return entries;
        };
    }

    private static List<String> encodings(FilenameEncodingDetectResult result) {
        return result.getCandidates().stream().map(Candidate::getEncoding).toList();
    }

    @Test
    @DisplayName("文件名都能按 UTF-8 解码时只给出 UTF-8，纯英文文件名不计入样本")
    void utf8Names_recommendUtf8Only() throws Exception {
        List<RawEntry> entries = files("UTF-8", "中文报告.docx", "テスト.txt");
        entries.add(new RawEntry("readme.md", false));

        FilenameEncodingDetectResult result = FilenameEncodingDetector.detect("/", lister(Map.of("/", entries)));

        assertTrue(result.isSuccess());
        assertEquals("UTF-8", result.getRecommendedEncoding());
        assertEquals(2, result.getSampleCount());
        assertEquals(List.of("UTF-8"), encodings(result));
        assertEquals(List.of("中文报告.docx", "テスト.txt"), result.getCandidates().getFirst().getSampleNames());
    }

    static Stream<Arguments> legacyEncodedNames() {
        return Stream.of(
                Arguments.of("GBK", List.of("中文文件夹", "测试报告.docx")),
                Arguments.of("Big5", List.of("繁體中文檔案", "資料夾")),
                Arguments.of("windows-1252", List.of("café", "résumé.txt")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("legacyEncodedNames")
    @DisplayName("旧式编码的文件名推荐对应编码，排在首位并给出正确的示例文件名")
    void legacyNames_recommendMatchingEncoding(String charset, List<String> names) throws Exception {
        FilenameEncodingDetectResult result = FilenameEncodingDetector.detect("/",
                lister(Map.of("/", files(charset, names.toArray(String[]::new)))));

        assertEquals(charset, result.getRecommendedEncoding());
        Candidate first = result.getCandidates().getFirst();
        assertEquals(charset, first.getEncoding());
        assertEquals(names, first.getSampleNames());
        assertEquals(names.size(), first.getDecodedCount());
    }

    @Test
    @DisplayName("Big5 文件名也能按 GBK 完整解码，但解码结果含私用区和西里尔字符，GBK 排在 Big5 之后")
    void big5Names_gbkDecodesButRanksLower() throws Exception {
        FilenameEncodingDetectResult result = FilenameEncodingDetector.detect("/",
                lister(Map.of("/", files("Big5", "繁體中文檔案", "資料夾"))));

        List<String> encodings = encodings(result);
        assertTrue(encodings.contains("GBK"), encodings.toString());
        assertTrue(encodings.indexOf("Big5") < encodings.indexOf("GBK"), encodings.toString());
    }

    @Test
    @DisplayName("与靠前候选解码结果完全相同的编码不重复列出")
    void identicalDecoding_listedOnce() throws Exception {
        FilenameEncodingDetectResult result = FilenameEncodingDetector.detect("/",
                lister(Map.of("/", files("GBK", "中文文件夹"))));

        List<String> encodings = encodings(result);
        assertTrue(encodings.contains("GBK"), encodings.toString());
        assertTrue(!encodings.contains("GB18030"), encodings.toString());
    }

    @Test
    @DisplayName("文件名混用多种编码时不推荐编码，候选按可解码数量降序排列")
    void mixedEncodings_noRecommendation() throws Exception {
        List<RawEntry> entries = files("UTF-8", "中文报告.docx");
        entries.addAll(files("GBK", "旧系统导出.xls", "财务"));

        FilenameEncodingDetectResult result = FilenameEncodingDetector.detect("/", lister(Map.of("/", entries)));

        assertTrue(result.isSuccess());
        assertNull(result.getRecommendedEncoding());
        assertEquals(3, result.getSampleCount());
        List<Integer> counts = result.getCandidates().stream().map(Candidate::getDecodedCount).toList();
        assertTrue(counts.stream().allMatch(count -> count < 3), counts.toString());
        assertEquals(counts.stream().sorted((a, b) -> b - a).toList(), counts);
    }

    @Test
    @DisplayName("没有非英文文件名时无法判断，不给出候选")
    void asciiOnly_noCandidates() throws Exception {
        FilenameEncodingDetectResult result = FilenameEncodingDetector.detect("/",
                lister(Map.of("/", List.of(new RawEntry("docs", false), new RawEntry("a.txt", false)))));

        assertTrue(result.isSuccess());
        assertNull(result.getRecommendedEncoding());
        assertEquals(0, result.getSampleCount());
        assertTrue(result.getCandidates().isEmpty());
    }

    @Test
    @DisplayName("按原始字节拼出子目录路径继续读取，跳过当前目录、上级目录和无法列出的子目录")
    void subdirectories_sampledWithRawPaths() throws Exception {
        String rawFolder = raw("资料", "GBK");
        Map<String, List<RawEntry>> tree = new HashMap<>();
        tree.put("/srv", List.of(
                new RawEntry(".", true),
                new RawEntry("..", true),
                new RawEntry("private", true),
                new RawEntry(rawFolder, true)));
        tree.put("/srv/" + rawFolder, files("GBK", "报告.txt"));

        FilenameEncodingDetectResult result = FilenameEncodingDetector.detect("/srv", lister(tree));

        assertEquals("GBK", result.getRecommendedEncoding());
        assertEquals(List.of("资料", "报告.txt"), result.getCandidates().getFirst().getSampleNames());
    }

    @Test
    @DisplayName("基路径含非 ASCII 字符时从最近的纯 ASCII 上级目录开始读取")
    void nonAsciiBasePath_startsFromAsciiAncestor() throws Exception {
        FilenameEncodingDetectResult result = FilenameEncodingDetector.detect("/data/中文/子目录",
                lister(Map.of("/data", files("GBK", "中文"))));

        assertEquals("GBK", result.getRecommendedEncoding());
    }

    @Test
    @DisplayName("起始目录无法列出时抛出原始异常")
    void startDirectoryFailure_propagates() {
        IOException e = assertThrows(IOException.class,
                () -> FilenameEncodingDetector.detect("/missing", lister(Map.of())));

        assertEquals("550 No such directory: /missing", e.getMessage());
    }

}