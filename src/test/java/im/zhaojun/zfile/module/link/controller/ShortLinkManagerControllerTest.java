package im.zhaojun.zfile.module.link.controller;

import im.zhaojun.zfile.module.link.model.request.QueryShortLinkLogRequest;
import im.zhaojun.zfile.module.link.model.request.ShortLinkResult;
import im.zhaojun.zfile.module.link.service.ShortLinkService;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("ShortLinkManagerController 导出")
class ShortLinkManagerControllerTest {

    @Mock
    private ShortLinkService shortLinkService;

    @InjectMocks
    private ShortLinkManagerController controller;

    @TempDir
    private Path tempDir;

    private static ShortLinkResult result(int id, String username, String nickname, String key) {
        ShortLinkResult result = new ShortLinkResult();
        result.setId(id);
        result.setUsername(username);
        result.setNickname(nickname);
        result.setStorageName("本地存储");
        result.setStorageType(StorageTypeEnum.LOCAL);
        result.setShortKey(key);
        result.setUrl("/docs/" + key + ".txt");
        result.setCreateDate(Timestamp.valueOf("2024-03-01 10:20:30"));
        return result;
    }

    @Test
    @DisplayName("导出的表格包含表头与每条短链的创建者显示名、存储源、永久链接的空过期时间")
    void exportExcel_shouldWriteHeaderAndRows() throws IOException {
        QueryShortLinkLogRequest request = new QueryShortLinkLogRequest();
        when(shortLinkService.getAdminShortLinkExportList(request))
                .thenReturn(List.of(result(1, "alice", "Alice", "key111"), result(2, null, null, "key222")));
        MockHttpServletResponse response = new MockHttpServletResponse();

        controller.exportExcel(request, response);

        assertEquals("application/octet-stream", response.getContentType());
        String sharedStrings = readEntry(response.getContentAsByteArray(), "xl/sharedStrings.xml");
        for (String expected : List.of("创建用户", "存储源类型", "Alice(alice)", "本地存储",
                "key111", "/docs/key222.txt", "2024-03-01 10:20:30", "-")) {
            assertTrue(sharedStrings.contains(expected), expected);
        }
        assertTrue(readEntry(response.getContentAsByteArray(), "xl/workbook.xml").contains("短链列表"));
    }

    private String readEntry(byte[] xlsx, String name) throws IOException {
        Path file = Files.write(tempDir.resolve("export.xlsx"), xlsx);
        try (ZipFile zip = new ZipFile(file.toFile())) {
            ZipEntry entry = zip.getEntry(name);
            if (entry == null) {
                throw new AssertionError("缺少 " + name);
            }
            return HtmlUtils.htmlUnescape(new String(zip.getInputStream(entry).readAllBytes(), StandardCharsets.UTF_8));
        }
    }

}