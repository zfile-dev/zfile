package im.zhaojun.zfile.module.link.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("链接地址工具类")
class LinkKeyUtilsTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "/docs/a.txt|https://zfile.example/directlink/local/docs/a.txt",
            "/docs/a b+c#1?.txt|https://zfile.example/directlink/local/docs/a%20b%2Bc%231%3F.txt",
            "/100%25 done/中文.txt|https://zfile.example/directlink/local/100%2525%20done/%E4%B8%AD%E6%96%87.txt"
    })
    @DisplayName("路径直链按路径段编码文件路径，保留目录分隔符")
    void buildPathLinkUrl_shouldEncodePathSegments(String filePath, String expected) {
        assertEquals(expected, LinkKeyUtils.buildPathLinkUrl("https://zfile.example", "/directlink", "local", filePath));
    }

}