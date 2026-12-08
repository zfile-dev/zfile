package im.zhaojun.zfile.module.share.controller;

import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.share.model.dto.ShareEntryDTO;
import im.zhaojun.zfile.module.share.model.enums.ShareEntryTypeEnum;
import im.zhaojun.zfile.module.share.model.enums.ShareTypeEnum;
import im.zhaojun.zfile.module.share.model.request.ShareLinkListRequest;
import im.zhaojun.zfile.module.share.model.result.ShareLinkResult;
import im.zhaojun.zfile.module.share.service.ShareLinkService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.w3c.dom.Document;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;
import java.util.zip.ZipFile;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link ShareFileManagerController} 控制器测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ShareFileManagerController 控制器测试")
class ShareFileManagerControllerTest {

    @Mock
    private ShareLinkService shareLinkService;

    @Mock
    private SystemConfigService systemConfigService;

    @InjectMocks
    private ShareFileManagerController controller;

    @Nested
    @DisplayName("exportExcel")
    class ExportExcelTest {

        @Test
        @DisplayName("导出分享应按查询条件写入 Excel 响应")
        void exportExcel_shouldWriteWorkbook() throws Exception {
            ShareLinkListRequest request = new ShareLinkListRequest();
            ShareLinkResult item = new ShareLinkResult();
            item.setShareKey("share 1/二");
            item.setUsername("admin");
            item.setNickname("管理员");
            item.setStorageName("本地存储");
            item.setSharePath("/docs");
            item.setShareEntries(List.of(new ShareEntryDTO("report.pdf", ShareEntryTypeEnum.FILE)));
            item.setShareType(ShareTypeEnum.FILE);
            item.setNeedPassword(true);
            item.setPassword("pwd123");
            item.setCreateDate(new Date());
            item.setAccessCount(2);
            item.setDownloadCount(1);
            item.setExpired(false);
            when(shareLinkService.getAdminShareExportList(request)).thenReturn(List.of(item));
            when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://zfile.example/");
            MockHttpServletResponse response = new MockHttpServletResponse();

            controller.exportExcel(request, response);

            verify(shareLinkService).getAdminShareExportList(request);
            assertEquals(MediaType.APPLICATION_OCTET_STREAM_VALUE, response.getContentType());
            assertTrue(response.getContentAsByteArray().length > 0);
            String workbookXml = readZipText(response.getContentAsByteArray());
            assertTrue(workbookXml.contains("分享链接"));
            assertTrue(workbookXml.contains("https://zfile.example/share/share%201%2F%E4%BA%8C"));
            assertTrue(workbookXml.contains("分享密码"));
            assertTrue(workbookXml.contains("pwd123"));
        }

    }

    private String readZipText(byte[] content) throws IOException {
        Path tempFile = Files.createTempFile("share-export-", ".xlsx");
        Files.write(tempFile, content);
        StringBuilder builder = new StringBuilder();
        DocumentBuilderFactory documentBuilderFactory = DocumentBuilderFactory.newInstance();
        try {
            documentBuilderFactory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            documentBuilderFactory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
        try (ZipFile zipFile = new ZipFile(tempFile.toFile())) {
            zipFile.stream()
                    .filter(entry -> !entry.isDirectory() && entry.getName().endsWith(".xml"))
                    .forEach(entry -> {
                        try (InputStream inputStream = zipFile.getInputStream(entry)) {
                            Document document = documentBuilderFactory.newDocumentBuilder().parse(inputStream);
                            builder.append(document.getDocumentElement().getTextContent());
                        } catch (Exception e) {
                            throw new AssertionError(e);
                        }
                    });
        } finally {
            Files.deleteIfExists(tempFile);
        }
        return builder.toString();
    }

}