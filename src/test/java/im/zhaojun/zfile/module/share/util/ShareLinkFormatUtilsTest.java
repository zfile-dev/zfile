package im.zhaojun.zfile.module.share.util;

import im.zhaojun.zfile.module.share.model.dto.ShareEntryDTO;
import im.zhaojun.zfile.module.share.model.result.ShareLinkResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * ShareLinkFormatUtils 工具类测试
 *
 * @author zhaojun
 */
@DisplayName("ShareLinkFormatUtils 工具类测试")
class ShareLinkFormatUtilsTest {

    @Nested
    @DisplayName("buildShareUrl 方法测试")
    class BuildShareUrlTest {

        @Test
        @DisplayName("拼接后端地址与编码后的分享 key")
        void buildShareUrl_normalKey() {
            assertEquals("https://demo.zfile.com/share/abc123",
                    ShareLinkFormatUtils.buildShareUrl("https://demo.zfile.com", "abc123"));
        }

        @Test
        @DisplayName("后端地址尾部斜杠不产生重复斜杠")
        void buildShareUrl_trailingSlashBackend() {
            assertEquals("https://demo.zfile.com/share/abc123",
                    ShareLinkFormatUtils.buildShareUrl("https://demo.zfile.com/", "abc123"));
        }

        @Test
        @DisplayName("分享 key 中的特殊字符被路径段编码")
        void buildShareUrl_keyWithSpecialChars() {
            assertEquals("https://demo.zfile.com/share/a%20b",
                    ShareLinkFormatUtils.buildShareUrl("https://demo.zfile.com", "a b"));
        }

    }

    @Nested
    @DisplayName("formatShareEntries 方法测试")
    class FormatShareEntriesTest {

        @Test
        @DisplayName("空条目列表返回占位符")
        void formatShareEntries_emptyEntries() {
            ShareLinkResult result = new ShareLinkResult();
            result.setShareEntries(List.of());

            assertEquals("-", ShareLinkFormatUtils.formatShareEntries(result));

            result.setShareEntries(null);
            assertEquals("-", ShareLinkFormatUtils.formatShareEntries(result));
        }

        @Test
        @DisplayName("没有条目的分享返回分享目录名，分享目录为根目录时返回占位符")
        void formatShareEntries_folderRootShare_returnsFolderName() {
            ShareLinkResult result = new ShareLinkResult();
            result.setShareEntries(List.of());
            result.setSharePath("/users/demo/docs/");

            assertEquals("docs", ShareLinkFormatUtils.formatShareEntries(result));

            result.setSharePath("/");
            assertEquals("-", ShareLinkFormatUtils.formatShareEntries(result));
        }

        @Test
        @DisplayName("多个条目名称以逗号连接，空名称被过滤")
        void formatShareEntries_joinsNamesAndFiltersEmpty() {
            ShareLinkResult result = new ShareLinkResult();
            result.setShareEntries(List.of(
                    entry("a.txt"),
                    entry(""),
                    entry("b/")));

            assertEquals("a.txt, b/", ShareLinkFormatUtils.formatShareEntries(result));
        }

    }

    private ShareEntryDTO entry(String name) {
        ShareEntryDTO dto = new ShareEntryDTO();
        dto.setName(name);
        return dto;
    }

}